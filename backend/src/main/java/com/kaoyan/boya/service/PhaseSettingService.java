package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.kaoyan.boya.common.BusinessException;
import com.kaoyan.boya.common.StudyDayClock;
import com.kaoyan.boya.domain.entity.AppSetting;
import com.kaoyan.boya.domain.entity.StudyPhaseConfig;
import com.kaoyan.boya.mapper.AppSettingMapper;
import com.kaoyan.boya.mapper.StudyPhaseConfigMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class PhaseSettingService {
    private final AppSettingMapper settingMapper;
    private final StudyPhaseConfigMapper phaseMapper;

    public PhaseSettingService(AppSettingMapper settingMapper, StudyPhaseConfigMapper phaseMapper) {
        this.settingMapper = settingMapper;
        this.phaseMapper = phaseMapper;
    }

    public AppSetting getSettings() {
        AppSetting s = settingMapper.selectById(1L);
        if (s == null) {
            throw new BusinessException(404, "全局配置尚未初始化");
        }
        return s;
    }

    @Transactional
    public AppSetting updateSettings(SettingUpdateReq req) {
        AppSetting s = getSettings();
        if (req.examDate() != null) s.setExamDate(req.examDate());
        if (req.bufferMode() != null) s.setBufferMode(req.bufferMode());
        if (req.dailyNewLimit() != null) s.setDailyNewLimit(Math.max(0, Math.min(100, req.dailyNewLimit())));
        if (req.bufferReviewCap() != null) s.setBufferReviewCap(Math.max(5, Math.min(100, req.bufferReviewCap())));
        if (req.heatmapTheme() != null && List.of("JADE", "AMBER", "GREEN").contains(req.heatmapTheme())) {
            s.setHeatmapTheme(req.heatmapTheme());
        }
        if (req.llmBaseUrl() != null) s.setLlmBaseUrl(req.llmBaseUrl().trim());
        if (req.llmModel() != null) s.setLlmModel(req.llmModel().trim());
        if (req.llmProxyHost() != null) s.setLlmProxyHost(req.llmProxyHost().trim());
        if (req.llmProxyPort() != null) s.setLlmProxyPort(Math.max(0, req.llmProxyPort()));
        if (req.cityName() != null && !req.cityName().isBlank()) s.setCityName(req.cityName().trim());
        if (req.cityLat() != null) s.setCityLat(req.cityLat());
        if (req.cityLon() != null) s.setCityLon(req.cityLon());
        if (req.shareJournalMoodWithAgent() != null) s.setShareJournalMoodWithAgent(req.shareJournalMoodWithAgent());
        s.setUpdatedAt(OffsetDateTime.now());
        settingMapper.updateById(s);
        return s;
    }

    public List<StudyPhaseConfig> listPhases() {
        return phaseMapper.selectList(new LambdaQueryWrapper<StudyPhaseConfig>()
                .orderByAsc(StudyPhaseConfig::getSortOrder));
    }

    public CurrentPhaseView getCurrentPhase() {
        AppSetting setting = getSettings();
        List<StudyPhaseConfig> phases = listPhases();
        if (phases.isEmpty()) {
            throw new BusinessException(404, "未配置备考阶段");
        }

        LocalDate today = StudyDayClock.today();
        StudyPhaseConfig active = phases.stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsManualActive()))
                .findFirst()
                .orElse(null);

        String mode = "MANUAL";
        if (active == null) {
            mode = "AUTO";
            active = phases.stream()
                    .filter(p -> !today.isBefore(p.getStartDate()) && !today.isAfter(p.getEndDate()))
                    .findFirst()
                    .orElseGet(() -> today.isBefore(phases.get(0).getStartDate())
                            ? phases.get(0)
                            : phases.get(phases.size() - 1));
        }

        long countdownDays = ChronoUnit.DAYS.between(today, setting.getExamDate());
        return new CurrentPhaseView(active, mode, today, setting.getExamDate(), countdownDays, setting);
    }

    @Transactional
    public StudyPhaseConfig updatePhase(String phaseCode, PhaseUpdateReq req) {
        StudyPhaseConfig phase = findByCode(phaseCode);
        if (req.phaseName() != null && !req.phaseName().isBlank()) phase.setPhaseName(req.phaseName().trim());
        if (req.startDate() != null) phase.setStartDate(req.startDate());
        if (req.endDate() != null) phase.setEndDate(req.endDate());
        if (phase.getEndDate().isBefore(phase.getStartDate())) {
            throw new BusinessException("阶段结束日期不能早于开始日期");
        }
        if (req.targetRetention() != null) {
            phase.setTargetRetention(Math.max(0.75, Math.min(0.98, req.targetRetention())));
        }
        if (req.focusMinutes() != null) {
            phase.setFocusMinutes(Math.max(15, Math.min(180, req.focusMinutes())));
        }
        if (req.breakMinutes() != null) {
            phase.setBreakMinutes(Math.max(5, Math.min(45, req.breakMinutes())));
        }
        if (req.description() != null) phase.setDescription(req.description().trim());
        phase.setUpdatedAt(OffsetDateTime.now());
        phaseMapper.updateById(phase);
        return phase;
    }

    @Transactional
    public CurrentPhaseView overridePhase(String phaseCode) {
        findByCode(phaseCode);
        List<StudyPhaseConfig> all = listPhases();
        for (StudyPhaseConfig p : all) {
            boolean match = p.getPhaseCode().equals(phaseCode);
            if (!Boolean.valueOf(match).equals(p.getIsManualActive())) {
                p.setIsManualActive(match);
                p.setUpdatedAt(OffsetDateTime.now());
                phaseMapper.updateById(p);
            }
        }
        return getCurrentPhase();
    }

    @Transactional
    public CurrentPhaseView resetAutoPhase() {
        List<StudyPhaseConfig> all = listPhases();
        for (StudyPhaseConfig p : all) {
            if (Boolean.TRUE.equals(p.getIsManualActive())) {
                p.setIsManualActive(false);
                p.setUpdatedAt(OffsetDateTime.now());
                phaseMapper.updateById(p);
            }
        }
        return getCurrentPhase();
    }

    public StudyPhaseConfig findByCode(String phaseCode) {
        StudyPhaseConfig phase = phaseMapper.selectOne(new LambdaQueryWrapper<StudyPhaseConfig>()
                .eq(StudyPhaseConfig::getPhaseCode, phaseCode));
        if (phase == null) {
            throw new BusinessException(404, "未找到阶段: " + phaseCode);
        }
        return phase;
    }

    public record SettingUpdateReq(
            LocalDate examDate,
            Boolean bufferMode,
            Integer dailyNewLimit,
            Integer bufferReviewCap,
            String heatmapTheme,
            String llmBaseUrl,
            String llmModel,
            String llmProxyHost,
            Integer llmProxyPort,
            String cityName,
            Double cityLat,
            Double cityLon,
            Boolean shareJournalMoodWithAgent
    ) {}

    public record PhaseUpdateReq(
            String phaseName,
            LocalDate startDate,
            LocalDate endDate,
            Double targetRetention,
            Integer focusMinutes,
            Integer breakMinutes,
            String description
    ) {}

    public record CurrentPhaseView(
            StudyPhaseConfig activePhase,
            String mode,
            LocalDate studyDate,
            LocalDate examDate,
            long countdownDays,
            AppSetting settings
    ) {}
}
