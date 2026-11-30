package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kaoyan.boya.common.BusinessException;
import com.kaoyan.boya.common.StudyDayClock;
import com.kaoyan.boya.domain.entity.DailyJournal;
import com.kaoyan.boya.domain.entity.FocusSessionLog;
import com.kaoyan.boya.domain.entity.FsrsReviewLog;
import com.kaoyan.boya.mapper.DailyJournalMapper;
import com.kaoyan.boya.mapper.FocusSessionLogMapper;
import com.kaoyan.boya.mapper.FsrsReviewLogMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * V2 身心稳态服务：
 * - 周一至周六 3 秒睡眠微录 + 5 秒脑力饮食点选（复用 daily_journal.diet_payload JSONB）
 * - 周日华为运动健康官方导出 ZIP / JSON 一键解析精修
 * - 近 7 天睡眠/饮食与专注自主输出、FSRS 留存率联动诊断
 */
@Service
public class WellnessService {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final DailyJournalMapper journalMapper;
    private final FocusSessionLogMapper focusMapper;
    private final FsrsReviewLogMapper reviewLogMapper;
    private final JournalService journalService;

    public WellnessService(
            DailyJournalMapper journalMapper,
            FocusSessionLogMapper focusMapper,
            FsrsReviewLogMapper reviewLogMapper,
            JournalService journalService) {
        this.journalMapper = journalMapper;
        this.focusMapper = focusMapper;
        this.reviewLogMapper = reviewLogMapper;
        this.journalService = journalService;
    }

    @Transactional
    public JsonNode saveDailyWellness(LocalDate date, JsonNode incomingPayload) {
        LocalDate target = date != null ? date : StudyDayClock.today();
        DailyJournal journal = journalMapper.selectOne(new LambdaQueryWrapper<DailyJournal>()
                .eq(DailyJournal::getEntryDate, target));

        ObjectNode merged = (journal != null && journal.getDietPayload() != null && journal.getDietPayload().isObject())
                ? ((ObjectNode) journal.getDietPayload().deepCopy())
                : MAPPER.createObjectNode();

        if (incomingPayload != null && incomingPayload.isObject()) {
            if (incomingPayload.has("sleep") && incomingPayload.get("sleep").isObject()) {
                ObjectNode existingSleep = merged.has("sleep") && merged.get("sleep").isObject()
                        ? (ObjectNode) merged.get("sleep")
                        : MAPPER.createObjectNode();
                incomingPayload.get("sleep").fields().forEachRemaining(e -> existingSleep.set(e.getKey(), e.getValue()));
                if (!existingSleep.has("source")) {
                    existingSleep.put("source", "MANUAL_QUICK");
                }
                merged.set("sleep", existingSleep);
            }
            if (incomingPayload.has("diet") && incomingPayload.get("diet").isObject()) {
                ObjectNode existingDiet = merged.has("diet") && merged.get("diet").isObject()
                        ? (ObjectNode) merged.get("diet")
                        : MAPPER.createObjectNode();
                incomingPayload.get("diet").fields().forEachRemaining(e -> existingDiet.set(e.getKey(), e.getValue()));
                merged.set("diet", existingDiet);
            }
        }

        if (journal == null) {
            journal = new DailyJournal();
            journal.setEntryDate(target);
            journal.setTitle("");
            journal.setContent("");
            journal.setStudySnapshot(journalService.buildSnapshotForDate(target));
            journal.setDietPayload(merged);
            journal.setUpdatedAt(OffsetDateTime.now());
            journalMapper.insert(journal);
        } else {
            journal.setDietPayload(merged);
            journal.setUpdatedAt(OffsetDateTime.now());
            journalMapper.updateById(journal);
        }
        return merged;
    }

    /**
     * 解析华为运动健康官方导出压缩包 (.zip) 或睡眠 JSON (.json)，按唤醒日期覆盖精修 daily_journal.diet_payload.sleep。
     */
    @Transactional
    public HuaweiImportResult importHuaweiSleepFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("请上传华为运动健康导出的 .zip 或 .json 文件");
        }
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase() : "";
        Map<LocalDate, ObjectNode> parsedByDate = new LinkedHashMap<>();

        try {
            byte[] bytes = file.getBytes();
            if (filename.endsWith(".zip")) {
                try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                    ZipEntry entry;
                    while ((entry = zis.getNextEntry()) != null) {
                        if (entry.isDirectory()) continue;
                        String name = entry.getName().toLowerCase();
                        if (name.endsWith(".json") && (name.contains("sleep") || name.contains("health") || name.contains("motion"))) {
                            String text = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                            extractSleepRecordsFromJson(text, parsedByDate);
                        }
                    }
                }
            } else {
                String text = new String(bytes, StandardCharsets.UTF_8);
                extractSleepRecordsFromJson(text, parsedByDate);
            }
        } catch (BusinessException be) {
            throw be;
        } catch (Exception e) {
            throw new BusinessException("解析华为健康文件失败: " + e.getMessage());
        }

        if (parsedByDate.isEmpty()) {
            throw new BusinessException("未在文件中识别到有效睡眠记录，请确认上传的是华为运动健康睡眠 JSON 或官方隐私导出 ZIP");
        }

        List<LocalDate> importedDates = new ArrayList<>(parsedByDate.keySet());
        importedDates.sort(Comparator.naturalOrder());

        for (LocalDate d : importedDates) {
            ObjectNode wrapper = MAPPER.createObjectNode();
            wrapper.set("sleep", parsedByDate.get(d));
            saveDailyWellness(d, wrapper);
        }

        return new HuaweiImportResult(
                importedDates.size(),
                importedDates.stream().map(LocalDate::toString).toList(),
                "已从华为健康数据精修 " + importedDates.size() + " 天高精度睡眠记录"
        );
    }

    private void extractSleepRecordsFromJson(String jsonText, Map<LocalDate, ObjectNode> target) {
        if (jsonText == null || jsonText.isBlank()) return;
        try {
            JsonNode root = MAPPER.readTree(jsonText);
            collectSleepNodes(root, target);
        } catch (Exception ignored) {
        }
    }

    private void collectSleepNodes(JsonNode node, Map<LocalDate, ObjectNode> target) {
        if (node == null || node.isNull()) return;
        if (node.isArray()) {
            for (JsonNode item : node) {
                collectSleepNodes(item, target);
            }
            return;
        }
        if (!node.isObject()) return;

        // 1) 华为官方 health detail data 结构（含 samplePoints）
        if (node.has("samplePoints") && node.get("samplePoints").isArray()) {
            for (JsonNode sp : node.get("samplePoints")) {
                parseSingleHuaweiSamplePoint(sp, target);
            }
            return;
        }

        // 2) 直接的睡眠对象（官方扁平导出或标准 JSON 数组项）
        if (looksLikeSleepRecord(node)) {
            parseDirectSleepObject(node, target);
            return;
        }

        // 递归检查嵌套数组字段（如 data / records / sleepData）
        node.fields().forEachRemaining(entry -> {
            if (entry.getValue().isArray() || entry.getValue().isObject()) {
                collectSleepNodes(entry.getValue(), target);
            }
        });
    }

    private boolean looksLikeSleepRecord(JsonNode n) {
        return n.has("allSleepTime") || n.has("deepSleepTime") || n.has("sleepScore")
                || n.has("durationHours") || n.has("deepMinutes");
    }

    private void parseSingleHuaweiSamplePoint(JsonNode sp, Map<LocalDate, ObjectNode> target) {
        JsonNode val = sp.path("value");
        if (val.isTextual()) {
            try {
                val = MAPPER.readTree(val.asText());
            } catch (Exception ignored) {
                return;
            }
        }
        if (!val.isObject() || !looksLikeSleepRecord(val)) return;

        long startMs = sp.path("startTime").asLong(0);
        long endMs = sp.path("endTime").asLong(0);
        ObjectNode enriched = val.deepCopy();
        if (startMs > 0 && !enriched.has("startTime")) enriched.put("startTime", startMs);
        if (endMs > 0 && !enriched.has("endTime")) enriched.put("endTime", endMs);
        parseDirectSleepObject(enriched, target);
    }

    private void parseDirectSleepObject(JsonNode obj, Map<LocalDate, ObjectNode> target) {
        LocalDate entryDate = resolveSleepDate(obj);
        if (entryDate == null) return;

        int deepMin = obj.path("deepSleepTime").asInt(obj.path("deepMinutes").asInt(0));
        int lightMin = obj.path("shallowSleepTime").asInt(obj.path("lightMinutes").asInt(0));
        int remMin = obj.path("dreamTime").asInt(obj.path("remMinutes").asInt(0));
        int awakeMin = obj.path("wakeupTime").asInt(obj.path("awakeMinutes").asInt(0));
        int allMin = obj.path("allSleepTime").asInt(deepMin + lightMin + remMin);

        double durationHours = obj.has("durationHours")
                ? obj.path("durationHours").asDouble()
                : Math.round((allMin / 60.0) * 10.0) / 10.0;
        if (durationHours <= 0) return;

        ObjectNode sleep = MAPPER.createObjectNode();
        sleep.put("source", "HUAWEI_IMPORT");
        sleep.put("durationHours", durationHours);
        if (obj.has("sleepScore") && obj.path("sleepScore").asInt(0) > 0) {
            sleep.put("sleepScore", obj.path("sleepScore").asInt());
        }
        if (deepMin > 0) sleep.put("deepMinutes", deepMin);
        if (lightMin > 0) sleep.put("lightMinutes", lightMin);
        if (remMin > 0) sleep.put("remMinutes", remMin);
        if (awakeMin > 0) sleep.put("awakeMinutes", awakeMin);
        if (obj.has("restingHr") && obj.path("restingHr").asInt(0) > 0) {
            sleep.put("restingHr", obj.path("restingHr").asInt());
        } else if (obj.has("avgHeartRate") && obj.path("avgHeartRate").asInt(0) > 0) {
            sleep.put("restingHr", obj.path("avgHeartRate").asInt());
        }

        String bedtime = resolveTimeText(obj, "bedtime", "fallAsleepTime", "startTime");
        String wakeTime = resolveTimeText(obj, "wakeTime", "wakeupTimeStamp", "endTime");
        if (bedtime != null) sleep.put("bedtime", bedtime);
        if (wakeTime != null) sleep.put("wakeTime", wakeTime);

        target.put(entryDate, sleep);
    }

    private LocalDate resolveSleepDate(JsonNode obj) {
        if (obj.has("date") && obj.path("date").isTextual()) {
            try {
                return LocalDate.parse(obj.path("date").asText().substring(0, 10));
            } catch (Exception ignored) {
            }
        }
        long ts = obj.path("endTime").asLong(obj.path("wakeupTimeStamp").asLong(obj.path("startTime").asLong(0)));
        if (ts > 0) {
            // 兼容秒/毫秒/纳秒时间戳
            if (ts > 1_000_000_000_000_000L) ts = ts / 1_000_000L;
            else if (ts < 10_000_000_000L) ts = ts * 1000L;
            return Instant.ofEpochMilli(ts).atZone(StudyDayClock.DEFAULT_ZONE).toLocalDate();
        }
        return null;
    }

    private String resolveTimeText(JsonNode obj, String textKey, String altTsKey, String fallbackTsKey) {
        if (obj.has(textKey) && obj.path(textKey).isTextual() && !obj.path(textKey).asText().isBlank()) {
            return obj.path(textKey).asText();
        }
        long ts = obj.path(altTsKey).asLong(obj.path(fallbackTsKey).asLong(0));
        if (ts > 0) {
            if (ts > 1_000_000_000_000_000L) ts = ts / 1_000_000L;
            else if (ts < 10_000_000_000L) ts = ts * 1000L;
            return Instant.ofEpochMilli(ts).atZone(StudyDayClock.DEFAULT_ZONE).format(HH_MM);
        }
        return null;
    }

    public WeeklyWellnessView getWeeklyWellness() {
        LocalDate today = StudyDayClock.today();
        LocalDate weekStart = today.minusDays(6);

        List<DailyJournal> journals = journalMapper.selectList(new LambdaQueryWrapper<DailyJournal>()
                .ge(DailyJournal::getEntryDate, weekStart)
                .le(DailyJournal::getEntryDate, today));
        Map<LocalDate, DailyJournal> journalMap = journals.stream()
                .collect(Collectors.toMap(DailyJournal::getEntryDate, j -> j, (a, b) -> a));

        List<FocusSessionLog> sessions = focusMapper.selectList(new LambdaQueryWrapper<FocusSessionLog>()
                .eq(FocusSessionLog::getStatus, "COMPLETED")
                .ge(FocusSessionLog::getStudyDate, weekStart)
                .le(FocusSessionLog::getStudyDate, today));
        Map<LocalDate, List<FocusSessionLog>> sessionsByDay = sessions.stream()
                .collect(Collectors.groupingBy(FocusSessionLog::getStudyDate));

        List<FsrsReviewLog> reviews = reviewLogMapper.selectList(new LambdaQueryWrapper<FsrsReviewLog>()
                .ge(FsrsReviewLog::getReviewedAt, OffsetDateTime.ofInstant(StudyDayClock.startOfStudyDay(weekStart), StudyDayClock.DEFAULT_ZONE)));
        Map<LocalDate, List<FsrsReviewLog>> reviewsByDay = reviews.stream()
                .collect(Collectors.groupingBy(r -> StudyDayClock.toStudyDate(r.getReviewedAt())));

        List<WellnessDayPoint> days = new ArrayList<>();
        int carbCrashDays = 0;
        int lateCaffeineDays = 0;
        int huaweiImportedDays = 0;
        List<Double> sleepHoursList = new ArrayList<>();
        List<Integer> sleepScores = new ArrayList<>();

        for (LocalDate d = weekStart; !d.isAfter(today); d = d.plusDays(1)) {
            DailyJournal j = journalMap.get(d);
            JsonNode payload = j != null ? j.getDietPayload() : null;
            JsonNode sleep = payload != null ? payload.path("sleep") : null;
            JsonNode diet = payload != null ? payload.path("diet") : null;

            Double sleepHours = (sleep != null && sleep.has("durationHours")) ? sleep.path("durationHours").asDouble() : null;
            Integer sleepScore = (sleep != null && sleep.has("sleepScore") && sleep.path("sleepScore").asInt(0) > 0)
                    ? sleep.path("sleepScore").asInt() : null;
            Integer deepMinutes = (sleep != null && sleep.has("deepMinutes") && sleep.path("deepMinutes").asInt(0) > 0)
                    ? sleep.path("deepMinutes").asInt() : null;
            String sleepSource = (sleep != null && sleep.has("source")) ? sleep.path("source").asText("") : "";
            String lunch = (diet != null && diet.has("lunch")) ? diet.path("lunch").asText("") : "";
            String caffeine = (diet != null && diet.has("caffeine")) ? diet.path("caffeine").asText("") : "";

            if (sleepHours != null) sleepHoursList.add(sleepHours);
            if (sleepScore != null) sleepScores.add(sleepScore);
            if ("HUAWEI_IMPORT".equals(sleepSource)) huaweiImportedDays++;
            if ("HIGH_CARB".equals(lunch)) carbCrashDays++;
            if ("AFTER_14".equals(caffeine)) lateCaffeineDays++;

            int deepBlocks = (int) sessionsByDay.getOrDefault(d, List.of()).stream()
                    .filter(s -> "DEEP_OUTPUT".equals(s.getQualityMode())).count();
            List<FsrsReviewLog> dr = reviewsByDay.getOrDefault(d, List.of());
            double recallRate = dr.isEmpty() ? 0.0
                    : Math.round((dr.stream().filter(r -> r.getRating() >= 3).count() / (double) dr.size()) * 100.0) / 100.0;

            days.add(new WellnessDayPoint(
                    d, sleepHours, sleepScore, deepMinutes, sleepSource, lunch, caffeine, deepBlocks, recallRate
            ));
        }

        Double avgSleep = sleepHoursList.isEmpty() ? null
                : Math.round(sleepHoursList.stream().mapToDouble(Double::doubleValue).average().orElse(0.0) * 10.0) / 10.0;
        Integer avgScore = sleepScores.isEmpty() ? null
                : (int) Math.round(sleepScores.stream().mapToInt(Integer::intValue).average().orElse(0.0));

        List<String> insights = buildDiagnosis(days, avgSleep, carbCrashDays, lateCaffeineDays);

        return new WeeklyWellnessView(
                weekStart, today, avgSleep, avgScore,
                huaweiImportedDays, carbCrashDays, lateCaffeineDays,
                insights, days
        );
    }

    private List<String> buildDiagnosis(List<WellnessDayPoint> days, Double avgSleep, int carbDays, int lateCafDays) {
        List<String> res = new ArrayList<>();
        if (avgSleep == null) {
            res.add("本周暂无睡眠记录：平时可在「放空随笔」底部 3 秒微录，周日直接拖入华为运动健康数据包精修。");
            return res;
        }
        if (avgSleep < 6.8) {
            res.add(String.format("本周日均睡眠 %.1fh 偏短，建议今晚 23:30 前放下手机入睡，避免次日高数推导断电。", avgSleep));
        } else {
            res.add(String.format("本周日均睡眠 %.1fh 节奏稳健，保持规律入睡有利于海马体夜间记忆巩固。", avgSleep));
        }
        if (carbDays >= 2) {
            res.add("本周有 " + carbDays + " 天午餐为高碳水重油，注意观察下午 14:00 408/英语一时段是否出现晕碳犯困。");
        }
        if (lateCafDays >= 1) {
            res.add("本周有 " + lateCafDays + " 天在 14:00 后摄入咖啡因，周日导入华为手表数据后可重点对照当晚深睡时长变化。");
        }
        // 对比睡够 >= 7h 与 < 7h 的自主输出均值
        OptionalDouble goodSleepDeep = days.stream().filter(d -> d.sleepHours() != null && d.sleepHours() >= 7.0)
                .mapToInt(WellnessDayPoint::deepBlocks).average();
        OptionalDouble shortSleepDeep = days.stream().filter(d -> d.sleepHours() != null && d.sleepHours() < 7.0)
                .mapToInt(WellnessDayPoint::deepBlocks).average();
        if (goodSleepDeep.isPresent() && shortSleepDeep.isPresent()) {
            double diff = goodSleepDeep.getAsDouble() - shortSleepDeep.getAsDouble();
            if (diff >= 0.5) {
                res.add(String.format("数据对比：睡满 7h 以上的日子，日均高质量自主输出多 %.1f 块。", diff));
            }
        }
        return res;
    }

    public record HuaweiImportResult(int importedDays, List<String> dates, String message) {}

    public record WellnessDayPoint(
            LocalDate date,
            Double sleepHours,
            Integer sleepScore,
            Integer deepMinutes,
            String sleepSource,
            String lunch,
            String caffeine,
            int deepBlocks,
            double recallRate
    ) {}

    public record WeeklyWellnessView(
            LocalDate from,
            LocalDate to,
            Double avgSleepHours,
            Integer avgSleepScore,
            int huaweiImportedDays,
            int carbCrashDays,
            int lateCaffeineDays,
            List<String> insights,
            List<WellnessDayPoint> days
    ) {}
}
