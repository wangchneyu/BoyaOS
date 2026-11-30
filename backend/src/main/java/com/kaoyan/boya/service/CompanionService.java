package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kaoyan.boya.common.BusinessException;
import com.kaoyan.boya.domain.entity.AgentMemory;
import com.kaoyan.boya.domain.entity.AppSetting;
import com.kaoyan.boya.mapper.AgentMemoryMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * V2 全维个人考研陪伴服务：
 * - 个人长期记忆档案（吃穿住行学偏好）
 * - 本地免 Key 天气与穿衣/带伞提醒（Open-Meteo，30 分钟缓存 + 离线安全降级）
 * - 零 LLM 成本实时晨间/今日陪伴简报
 */
@Service
public class CompanionService {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> VALID_CATEGORIES = Set.of("STUDY", "SLEEP", "DIET", "CLOTHING", "HABIT", "MOOD");

    private final AgentMemoryMapper memoryMapper;
    private final PhaseSettingService phaseSettingService;
    private final WellnessService wellnessService;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .build();

    private volatile WeatherBrief cachedWeather;
    private volatile String cachedCityKey = "";
    private volatile Instant weatherCachedAt = Instant.EPOCH;

    public CompanionService(
            AgentMemoryMapper memoryMapper,
            PhaseSettingService phaseSettingService,
            WellnessService wellnessService) {
        this.memoryMapper = memoryMapper;
        this.phaseSettingService = phaseSettingService;
        this.wellnessService = wellnessService;
    }

    public List<AgentMemory> listMemories() {
        return memoryMapper.selectList(new LambdaQueryWrapper<AgentMemory>()
                .orderByDesc(AgentMemory::getPinned)
                .orderByDesc(AgentMemory::getUpdatedAt));
    }

    @Transactional
    public AgentMemory createMemory(MemoryReq req) {
        if (req.content() == null || req.content().isBlank()) {
            throw new BusinessException("记忆内容不能为空");
        }
        String cat = req.category() == null ? "HABIT" : req.category().trim().toUpperCase();
        if (!VALID_CATEGORIES.contains(cat)) cat = "HABIT";

        AgentMemory mem = new AgentMemory();
        mem.setCategory(cat);
        mem.setContent(req.content().trim());
        mem.setPinned(req.pinned() != null ? req.pinned() : Boolean.TRUE);
        mem.setUpdatedAt(OffsetDateTime.now());
        memoryMapper.insert(mem);
        return mem;
    }

    @Transactional
    public AgentMemory updateMemory(Long id, MemoryReq req) {
        AgentMemory mem = memoryMapper.selectById(id);
        if (mem == null) throw new BusinessException(404, "记忆条目不存在");
        if (req.category() != null && VALID_CATEGORIES.contains(req.category().trim().toUpperCase())) {
            mem.setCategory(req.category().trim().toUpperCase());
        }
        if (req.content() != null && !req.content().isBlank()) {
            mem.setContent(req.content().trim());
        }
        if (req.pinned() != null) {
            mem.setPinned(req.pinned());
        }
        mem.setUpdatedAt(OffsetDateTime.now());
        memoryMapper.updateById(mem);
        return mem;
    }

    @Transactional
    public void deleteMemory(Long id) {
        memoryMapper.deleteById(id);
    }

    public WeatherBrief getWeatherBrief() {
        AppSetting s = phaseSettingService.getSettings();
        String city = (s.getCityName() != null && !s.getCityName().isBlank()) ? s.getCityName() : "北京";
        double lat = s.getCityLat() != null ? s.getCityLat() : 39.9042;
        double lon = s.getCityLon() != null ? s.getCityLon() : 116.4074;
        String key = city + ":" + lat + ":" + lon;

        if (cachedWeather != null && key.equals(cachedCityKey)
                && Duration.between(weatherCachedAt, Instant.now()).toMinutes() < 30) {
            return cachedWeather;
        }

        try {
            String url = String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=Asia%%2FShanghai&forecast_days=1",
                    lat, lon);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() == 200) {
                JsonNode root = MAPPER.readTree(resp.body());
                double curTemp = root.path("current").path("temperature_2m").asDouble(Double.NaN);
                int wCode = root.path("current").path("weather_code").asInt(0);
                double maxT = root.path("daily").path("temperature_2m_max").path(0).asDouble(curTemp);
                double minT = root.path("daily").path("temperature_2m_min").path(0).asDouble(curTemp);
                int rainProb = root.path("daily").path("precipitation_probability_max").path(0).asInt(0);

                String cond = mapWmoCode(wCode);
                String tip = buildClothingTip(minT, maxT, rainProb, wCode);
                WeatherBrief brief = new WeatherBrief(
                        city, true,
                        Math.round(curTemp * 10.0) / 10.0,
                        Math.round(minT * 10.0) / 10.0,
                        Math.round(maxT * 10.0) / 10.0,
                        rainProb, cond, tip
                );
                cachedWeather = brief;
                cachedCityKey = key;
                weatherCachedAt = Instant.now();
                return brief;
            }
        } catch (Exception ignored) {
        }

        return new WeatherBrief(city, false, null, null, null, 0, "离线", "当前未连外网天气，出门去自习室前记得留意室外温差、备好外套与温水。");
    }

    public CompanionBriefing getDailyBriefing() {
        var phaseView = phaseSettingService.getCurrentPhase();
        WeatherBrief weather = getWeatherBrief();
        WellnessService.WeeklyWellnessView wellness = wellnessService.getWeeklyWellness();

        WellnessService.WellnessDayPoint latestDay = wellness.days().isEmpty()
                ? null : wellness.days().get(wellness.days().size() - 1);

        List<String> lines = new ArrayList<>();
        if (weather.online() && weather.tempMin() != null && weather.tempMax() != null) {
            lines.add(String.format("%s今日 %s %.0f°C~%.0f°C：%s",
                    weather.city(), weather.condition(), weather.tempMin(), weather.tempMax(), weather.clothingTip()));
        } else {
            lines.add(weather.clothingTip());
        }

        if (latestDay != null && latestDay.sleepHours() != null) {
            if (latestDay.sleepHours() < 6.5) {
                lines.add(String.format("最近睡眠 %.1fh 偏短，今天优先稳住核心自主输出，中午一定补足 20–30 分钟午休，别硬扛。", latestDay.sleepHours()));
            } else {
                lines.add(String.format("最近睡眠 %.1fh%s，精力底盘不错，适合上午高数直接开 75 分钟深度输出。",
                        latestDay.sleepHours(),
                        latestDay.sleepScore() != null ? "（华为睡眠分 " + latestDay.sleepScore() + "）" : ""));
            }
        } else {
            lines.add("早上瞄一眼华为手表，在「放空随笔」底部花 3 秒记下睡眠时长，我就能更准地帮你调配每天的强度。");
        }

        if (wellness.carbCrashDays() >= 2) {
            lines.add("这周午餐高碳水偏多，今天中午尽量选蛋白+蔬菜均衡搭配，防下午 14:00 晕碳。");
        }

        boolean suggestBuffer = wellness.avgSleepHours() != null && wellness.avgSleepHours() < 6.3
                && !Boolean.TRUE.equals(phaseView.settings().getBufferMode());

        return new CompanionBriefing(
                phaseView.activePhase().getPhaseName(),
                phaseView.countdownDays(),
                weather,
                wellness.avgSleepHours(),
                wellness.avgSleepScore(),
                suggestBuffer,
                lines
        );
    }

    private String mapWmoCode(int code) {
        if (code == 0) return "晴";
        if (code <= 3) return "多云";
        if (code <= 48) return "雾/霾";
        if (code <= 67) return "降雨";
        if (code <= 77) return "降雪";
        if (code <= 82) return "阵雨";
        return "雷阵雨";
    }

    private String buildClothingTip(double minT, double maxT, int rainProb, int code) {
        StringBuilder sb = new StringBuilder();
        if (maxT <= 8) sb.append("气温偏低，去自习室记得穿羽绒服/厚大衣护好颈背");
        else if (maxT <= 18) sb.append("早晚偏凉，建议洋葱式叠穿卫衣+外套方便室内外增减");
        else if (maxT <= 26) sb.append("体感舒适，薄长袖或透气短袖配薄开衫即可");
        else sb.append("天气较热，穿轻薄透气衣物并多补水");

        if (maxT - minT >= 10) sb.append("，昼夜温差较大");
        if (rainProb >= 40 || (code >= 51 && code <= 99)) sb.append("，有降水概率记得带伞");
        sb.append("。");
        return sb.toString();
    }

    public record MemoryReq(String category, String content, Boolean pinned) {}

    public record WeatherBrief(
            String city,
            boolean online,
            Double currentTemp,
            Double tempMin,
            Double tempMax,
            int rainProb,
            String condition,
            String clothingTip
    ) {}

    public record CompanionBriefing(
            String phaseName,
            long countdownDays,
            WeatherBrief weather,
            Double avgSleepHours,
            Integer avgSleepScore,
            boolean suggestBufferMode,
            List<String> lines
    ) {}
}
