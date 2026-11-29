package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kaoyan.boya.common.StudyDayClock;
import com.kaoyan.boya.domain.entity.DailyHabitLog;
import com.kaoyan.boya.mapper.DailyHabitLogMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;

@Service
public class HabitService {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final DailyHabitLogMapper habitMapper;
    private final PhaseSettingService phaseSettingService;

    public HabitService(DailyHabitLogMapper habitMapper, PhaseSettingService phaseSettingService) {
        this.habitMapper = habitMapper;
        this.phaseSettingService = phaseSettingService;
    }

    @Transactional
    public DailyHabitLog getOrInitToday() {
        LocalDate today = StudyDayClock.today();
        DailyHabitLog existing = habitMapper.selectOne(new LambdaQueryWrapper<DailyHabitLog>()
                .eq(DailyHabitLog::getStudyDate, today));
        var phaseView = phaseSettingService.getCurrentPhase();

        if (existing != null) {
            return existing;
        }

        ArrayNode checklist = MAPPER.createArrayNode();
        JsonNode defaults = phaseView.activePhase().getDefaultChecklist();
        if (defaults != null && defaults.isArray()) {
            for (JsonNode item : defaults) {
                ObjectNode copy = MAPPER.createObjectNode();
                copy.put("key", item.path("key").asText());
                copy.put("label", item.path("label").asText());
                copy.put("done", false);
                checklist.add(copy);
            }
        }

        DailyHabitLog log = new DailyHabitLog();
        log.setStudyDate(today);
        log.setPhaseCode(phaseView.activePhase().getPhaseCode());
        log.setChecklistJson(checklist);
        log.setNeuralReplayCount(0);
        log.setEnglishStudySeconds(0);
        log.setBrainDumpDone(false);
        log.setUpdatedAt(OffsetDateTime.now());
        habitMapper.insert(log);
        return log;
    }

    @Transactional
    public DailyHabitLog toggleHabit(ToggleHabitReq req) {
        DailyHabitLog log = getOrInitToday();
        if (req.key() != null && log.getChecklistJson() != null && log.getChecklistJson().isArray()) {
            ArrayNode updated = MAPPER.createArrayNode();
            for (JsonNode item : log.getChecklistJson()) {
                ObjectNode obj = item.deepCopy();
                if (req.key().equals(obj.path("key").asText())) {
                    boolean next = req.done() != null ? req.done() : !obj.path("done").asBoolean(false);
                    obj.put("done", next);
                    if ("brain_dump".equals(req.key())) {
                        log.setBrainDumpDone(next);
                    }
                }
                updated.add(obj);
            }
            log.setChecklistJson(updated);
        }
        if (req.brainDumpDone() != null) {
            log.setBrainDumpDone(req.brainDumpDone());
        }
        log.setUpdatedAt(OffsetDateTime.now());
        habitMapper.updateById(log);
        return log;
    }

    @Transactional
    public DailyHabitLog incrementNeuralReplay() {
        DailyHabitLog log = getOrInitToday();
        log.setNeuralReplayCount((log.getNeuralReplayCount() == null ? 0 : log.getNeuralReplayCount()) + 1);
        log.setUpdatedAt(OffsetDateTime.now());
        habitMapper.updateById(log);
        return log;
    }

    @Transactional
    public DailyHabitLog addEnglishStudySeconds(int deltaSeconds) {
        DailyHabitLog log = getOrInitToday();
        int clamped = Math.max(1, Math.min(300, deltaSeconds));
        int cur = log.getEnglishStudySeconds() == null ? 0 : log.getEnglishStudySeconds();
        log.setEnglishStudySeconds(cur + clamped);
        log.setUpdatedAt(OffsetDateTime.now());
        habitMapper.updateById(log);
        return log;
    }

    public record ToggleHabitReq(String key, Boolean done, Boolean brainDumpDone) {}
    public record AddEnglishTimeReq(int deltaSeconds) {}
}
