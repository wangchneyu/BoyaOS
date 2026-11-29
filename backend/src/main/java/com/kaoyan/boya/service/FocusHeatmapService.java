package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.kaoyan.boya.common.BusinessException;
import com.kaoyan.boya.common.StudyDayClock;
import com.kaoyan.boya.domain.entity.DailyHabitLog;
import com.kaoyan.boya.domain.entity.DailyJournal;
import com.kaoyan.boya.domain.entity.FocusSessionLog;
import com.kaoyan.boya.domain.entity.FsrsReviewLog;
import com.kaoyan.boya.mapper.DailyHabitLogMapper;
import com.kaoyan.boya.mapper.DailyJournalMapper;
import com.kaoyan.boya.mapper.FocusSessionLogMapper;
import com.kaoyan.boya.mapper.FsrsReviewLogMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class FocusHeatmapService {
    private static final Set<String> VALID_SUBJECTS = Set.of("MATH", "CS408", "ENGLISH", "POLITICS", "PREHEAT");
    private static final Set<String> VALID_QUALITY = Set.of("DEEP_OUTPUT", "PASSIVE_WATCH");

    private final FocusSessionLogMapper focusMapper;
    private final DailyHabitLogMapper habitMapper;
    private final FsrsReviewLogMapper reviewLogMapper;
    private final DailyJournalMapper journalMapper;
    private final PhaseSettingService phaseSettingService;

    public FocusHeatmapService(
            FocusSessionLogMapper focusMapper,
            DailyHabitLogMapper habitMapper,
            FsrsReviewLogMapper reviewLogMapper,
            DailyJournalMapper journalMapper,
            PhaseSettingService phaseSettingService) {
        this.focusMapper = focusMapper;
        this.habitMapper = habitMapper;
        this.reviewLogMapper = reviewLogMapper;
        this.journalMapper = journalMapper;
        this.phaseSettingService = phaseSettingService;
    }

    public List<FocusSessionLog> listRunningSessions() {
        return focusMapper.selectList(new LambdaQueryWrapper<FocusSessionLog>()
                .eq(FocusSessionLog::getStatus, "RUNNING")
                .orderByDesc(FocusSessionLog::getStartedAt));
    }

    @Transactional
    public FocusSessionLog startSession(StartFocusReq req) {
        String subject = normalizeSubject(req.subject());
        var current = phaseSettingService.getCurrentPhase();
        int minutes = req.durationMinutes() != null ? req.durationMinutes() : current.activePhase().getFocusMinutes();

        FocusSessionLog log = new FocusSessionLog();
        log.setStudyDate(StudyDayClock.today());
        log.setPhaseCode(current.activePhase().getPhaseCode());
        log.setSubject(subject);
        log.setDurationMinutes(Math.max(1, Math.min(240, minutes)));
        log.setRestCompleted(false);
        log.setIsBackfill(false);
        log.setStatus("RUNNING");
        log.setStartedAt(OffsetDateTime.now());
        focusMapper.insert(log);
        return log;
    }

    @Transactional
    public FocusSessionLog completeSession(Long id, CompleteFocusReq req) {
        FocusSessionLog log = focusMapper.selectById(id);
        if (log == null) {
            throw new BusinessException(404, "未找到专注记录");
        }
        if (!"RUNNING".equals(log.getStatus())) {
            throw new BusinessException("该专注记录已结算");
        }
        String quality = validateQuality(req.qualityMode());
        log.setQualityMode(quality);
        log.setRestCompleted(Boolean.TRUE.equals(req.restCompleted()));
        if (req.actualMinutes() != null && req.actualMinutes() > 0) {
            log.setDurationMinutes(Math.min(240, req.actualMinutes()));
        }
        log.setStatus("COMPLETED");
        log.setCompletedAt(OffsetDateTime.now());
        focusMapper.updateById(log);
        return log;
    }

    @Transactional
    public FocusSessionLog abandonSession(Long id) {
        FocusSessionLog log = focusMapper.selectById(id);
        if (log == null) {
            throw new BusinessException(404, "未找到专注记录");
        }
        log.setStatus("ABANDONED");
        log.setCompletedAt(OffsetDateTime.now());
        focusMapper.updateById(log);
        return log;
    }

    @Transactional
    public FocusSessionLog backfillToday(BackfillFocusReq req) {
        LocalDate today = StudyDayClock.today();
        String subject = normalizeSubject(req.subject());
        String quality = validateQuality(req.qualityMode());
        var current = phaseSettingService.getCurrentPhase();

        FocusSessionLog log = new FocusSessionLog();
        log.setStudyDate(today);
        log.setPhaseCode(current.activePhase().getPhaseCode());
        log.setSubject(subject);
        log.setDurationMinutes(req.durationMinutes() != null ? Math.max(15, Math.min(240, req.durationMinutes())) : 75);
        log.setQualityMode(quality);
        log.setRestCompleted(Boolean.TRUE.equals(req.restCompleted()));
        log.setIsBackfill(true);
        log.setStatus("COMPLETED");
        OffsetDateTime now = OffsetDateTime.now();
        log.setStartedAt(now.minusMinutes(log.getDurationMinutes()));
        log.setCompletedAt(now);
        focusMapper.insert(log);
        return log;
    }

    public List<FocusSessionLog> listTodaySessions() {
        return focusMapper.selectList(new LambdaQueryWrapper<FocusSessionLog>()
                .eq(FocusSessionLog::getStudyDate, StudyDayClock.today())
                .eq(FocusSessionLog::getStatus, "COMPLETED")
                .orderByDesc(FocusSessionLog::getCompletedAt));
    }

    /**
     * 实时聚合全周期 GitHub 式热力矩阵（默认 2026-11-23 至 2027-12-20，支持按单科过滤）。
     */
    public HeatmapResponse getHeatmap(String subjectFilter, LocalDate from, LocalDate to) {
        LocalDate start = from != null ? from : LocalDate.of(2026, 11, 23);
        LocalDate end = to != null ? to : LocalDate.of(2027, 12, 20);
        String filter = (subjectFilter == null || subjectFilter.isBlank()) ? "ALL" : subjectFilter.toUpperCase();

        List<FocusSessionLog> sessions = focusMapper.selectList(new LambdaQueryWrapper<FocusSessionLog>()
                .eq(FocusSessionLog::getStatus, "COMPLETED")
                .ge(FocusSessionLog::getStudyDate, start)
                .le(FocusSessionLog::getStudyDate, end));

        List<DailyHabitLog> habits = habitMapper.selectList(new LambdaQueryWrapper<DailyHabitLog>()
                .ge(DailyHabitLog::getStudyDate, start)
                .le(DailyHabitLog::getStudyDate, end));

        List<DailyJournal> journals = journalMapper.selectList(new LambdaQueryWrapper<DailyJournal>()
                .ge(DailyJournal::getEntryDate, start)
                .le(DailyJournal::getEntryDate, end));

        List<FsrsReviewLog> reviews = reviewLogMapper.selectList(new LambdaQueryWrapper<FsrsReviewLog>()
                .ge(FsrsReviewLog::getReviewedAt, OffsetDateTime.ofInstant(StudyDayClock.startOfStudyDay(start), StudyDayClock.DEFAULT_ZONE))
                .le(FsrsReviewLog::getReviewedAt, OffsetDateTime.ofInstant(StudyDayClock.endOfStudyDay(end), StudyDayClock.DEFAULT_ZONE)));

        Map<LocalDate, List<FocusSessionLog>> sessionsByDay = sessions.stream()
                .collect(Collectors.groupingBy(FocusSessionLog::getStudyDate));
        Map<LocalDate, DailyHabitLog> habitByDay = habits.stream()
                .collect(Collectors.toMap(DailyHabitLog::getStudyDate, h -> h, (a, b) -> a));
        Map<LocalDate, DailyJournal> journalByDay = journals.stream()
                .collect(Collectors.toMap(DailyJournal::getEntryDate, j -> j, (a, b) -> a));
        Map<LocalDate, List<FsrsReviewLog>> reviewsByDay = reviews.stream()
                .collect(Collectors.groupingBy(r -> StudyDayClock.toStudyDate(r.getReviewedAt())));

        List<HeatmapDayCell> days = new ArrayList<>();
        int totalDeepBlocks = 0;
        int totalPassiveBlocks = 0;
        int activeDays = 0;

        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            List<FocusSessionLog> daySessions = sessionsByDay.getOrDefault(d, List.of());
            List<FocusSessionLog> scopedSessions = "ALL".equals(filter)
                    ? daySessions
                    : daySessions.stream().filter(s -> filter.equals(s.getSubject())).toList();

            int deepCount = (int) scopedSessions.stream().filter(s -> "DEEP_OUTPUT".equals(s.getQualityMode())).count();
            int passiveCount = (int) scopedSessions.stream().filter(s -> "PASSIVE_WATCH".equals(s.getQualityMode())).count();
            int restCount = (int) scopedSessions.stream().filter(s -> Boolean.TRUE.equals(s.getRestCompleted())).count();
            int totalMinutes = scopedSessions.stream().mapToInt(FocusSessionLog::getDurationMinutes).sum();

            Map<String, Integer> subjectCounts = new LinkedHashMap<>();
            for (FocusSessionLog s : daySessions) {
                subjectCounts.merge(s.getSubject(), 1, Integer::sum);
            }

            List<FsrsReviewLog> dayReviews = reviewsByDay.getOrDefault(d, List.of());
            int reviewedCount = dayReviews.size();
            double recallRate = reviewedCount == 0 ? 0.0
                    : dayReviews.stream().filter(r -> r.getRating() >= 3).count() / (double) reviewedCount;

            DailyHabitLog habit = habitByDay.get(d);
            boolean brainDump = habit != null && Boolean.TRUE.equals(habit.getBrainDumpDone());
            int enSeconds = habit != null && habit.getEnglishStudySeconds() != null ? habit.getEnglishStudySeconds() : 0;
            DailyJournal journal = journalByDay.get(d);
            boolean hasJournal = journal != null && journal.getContent() != null && !journal.getContent().isBlank();
            String journalExcerpt = hasJournal
                    ? journal.getContent().strip().substring(0, Math.min(48, journal.getContent().strip().length()))
                    : "";

            int level = computeHeatmapLevel(filter, deepCount, passiveCount, restCount, reviewedCount, brainDump);
            if (level > 0) activeDays++;
            totalDeepBlocks += deepCount;
            totalPassiveBlocks += passiveCount;

            days.add(new HeatmapDayCell(
                    d, level, deepCount, passiveCount, totalMinutes, subjectCounts,
                    reviewedCount, Math.round(recallRate * 100.0) / 100.0,
                    enSeconds, brainDump, hasJournal, journal != null ? journal.getEnergyScore() : null, journalExcerpt
            ));
        }

        return new HeatmapResponse(
                filter, start, end, StudyDayClock.today(),
                activeDays, totalDeepBlocks, totalPassiveBlocks,
                phaseSettingService.listPhases(), days
        );
    }

    /**
     * 防伪勤奋染色规则：
     * - 综合视图：只有存在 DEEP_OUTPUT 才可突破 Lv.2；Lv.4 要求 >=3 个 DEEP_OUTPUT 且（休息达标或 BrainDump/FSRS）；纯被动听课封顶 Lv.2。
     * - 单科视图：按该科有效专注块数分阶，同样限制 PASSIVE_WATCH 封顶 Lv.2。
     */
    public static int computeHeatmapLevel(
            String filter, int deepCount, int passiveCount, int restCount, int fsrsReviewed, boolean brainDump) {
        if ("ALL".equals(filter)) {
            if (deepCount == 0 && passiveCount == 0 && fsrsReviewed < 5 && !brainDump) {
                return 0;
            }
            if (deepCount == 0) {
                // 纯听课或仅有少量刷词，封顶 Lv.2
                return (passiveCount >= 2 || (passiveCount >= 1 && fsrsReviewed >= 10)) ? 2 : 1;
            }
            if (deepCount >= 3 && (restCount >= 2 || brainDump || fsrsReviewed >= 15)) {
                return 4;
            }
            if (deepCount >= 2 || (deepCount == 1 && (fsrsReviewed >= 10 || brainDump))) {
                return 3;
            }
            return 2;
        } else {
            if (deepCount == 0 && passiveCount == 0) {
                return ("ENGLISH".equals(filter) && fsrsReviewed >= 10) ? 2 : ("ENGLISH".equals(filter) && fsrsReviewed > 0 ? 1 : 0);
            }
            if (deepCount == 0) {
                return passiveCount >= 2 ? 2 : 1;
            }
            if (deepCount >= 2 && restCount >= 1) return 4;
            if (deepCount >= 2) return 3;
            return 2;
        }
    }

    public WeeklyInsights getWeeklyInsights() {
        LocalDate today = StudyDayClock.today();
        LocalDate weekStart = today.minusDays(6);

        List<FocusSessionLog> weekSessions = focusMapper.selectList(new LambdaQueryWrapper<FocusSessionLog>()
                .eq(FocusSessionLog::getStatus, "COMPLETED")
                .ge(FocusSessionLog::getStudyDate, weekStart)
                .le(FocusSessionLog::getStudyDate, today));

        Map<String, Integer> subjectMinutes = new LinkedHashMap<>();
        int deepCount = 0;
        int passiveCount = 0;
        for (FocusSessionLog s : weekSessions) {
            subjectMinutes.merge(s.getSubject(), s.getDurationMinutes(), Integer::sum);
            if ("DEEP_OUTPUT".equals(s.getQualityMode())) deepCount++;
            else passiveCount++;
        }

        List<FsrsReviewLog> weekReviews = reviewLogMapper.selectList(new LambdaQueryWrapper<FsrsReviewLog>()
                .ge(FsrsReviewLog::getReviewedAt, OffsetDateTime.ofInstant(StudyDayClock.startOfStudyDay(weekStart), StudyDayClock.DEFAULT_ZONE))
                .orderByAsc(FsrsReviewLog::getReviewedAt));

        List<DailyJournal> weekJournals = journalMapper.selectList(new LambdaQueryWrapper<DailyJournal>()
                .ge(DailyJournal::getEntryDate, weekStart)
                .le(DailyJournal::getEntryDate, today));
        Map<LocalDate, DailyJournal> journalMap = weekJournals.stream()
                .collect(Collectors.toMap(DailyJournal::getEntryDate, j -> j, (a, b) -> a));

        Map<LocalDate, List<FsrsReviewLog>> reviewsByDay = weekReviews.stream()
                .collect(Collectors.groupingBy(r -> StudyDayClock.toStudyDate(r.getReviewedAt())));
        Map<LocalDate, List<FocusSessionLog>> sessionsByDay = weekSessions.stream()
                .collect(Collectors.groupingBy(FocusSessionLog::getStudyDate));

        List<DailyTrendPoint> dailyTrend = new ArrayList<>();
        for (LocalDate d = weekStart; !d.isAfter(today); d = d.plusDays(1)) {
            List<FsrsReviewLog> dr = reviewsByDay.getOrDefault(d, List.of());
            double recallRate = dr.isEmpty() ? 0.0 : dr.stream().filter(r -> r.getRating() >= 3).count() / (double) dr.size();
            int dayDeep = (int) sessionsByDay.getOrDefault(d, List.of()).stream()
                    .filter(s -> "DEEP_OUTPUT".equals(s.getQualityMode())).count();
            DailyJournal j = journalMap.get(d);
            dailyTrend.add(new DailyTrendPoint(
                    d,
                    dayDeep,
                    dr.size(),
                    Math.round(recallRate * 100.0) / 100.0,
                    j != null ? j.getMoodScore() : null,
                    j != null ? j.getEnergyScore() : null
            ));
        }

        int totalReviews = weekReviews.size();
        double weeklyRecallRate = totalReviews == 0 ? 0.0
                : Math.round((weekReviews.stream().filter(r -> r.getRating() >= 3).count() / (double) totalReviews) * 1000.0) / 1000.0;

        return new WeeklyInsights(weekStart, today, deepCount, passiveCount, totalReviews, weeklyRecallRate, subjectMinutes, dailyTrend);
    }

    private String normalizeSubject(String s) {
        if (s == null) throw new BusinessException("科目不能为空");
        String upper = s.trim().toUpperCase();
        if (!VALID_SUBJECTS.contains(upper)) {
            throw new BusinessException("无效科目: " + s);
        }
        return upper;
    }

    private String validateQuality(String q) {
        if (q == null || !VALID_QUALITY.contains(q.trim().toUpperCase())) {
            throw new BusinessException("请选择专注质量（DEEP_OUTPUT 或 PASSIVE_WATCH）");
        }
        return q.trim().toUpperCase();
    }

    public record StartFocusReq(String subject, Integer durationMinutes) {}
    public record CompleteFocusReq(String qualityMode, Boolean restCompleted, Integer actualMinutes) {}
    public record BackfillFocusReq(String subject, Integer durationMinutes, String qualityMode, Boolean restCompleted) {}

    public record HeatmapDayCell(
            LocalDate date,
            int level,
            int deepBlocks,
            int passiveBlocks,
            int totalMinutes,
            Map<String, Integer> subjectCounts,
            int fsrsReviewed,
            double recallRate,
            int englishStudySeconds,
            boolean brainDumpDone,
            boolean hasJournal,
            Short energyScore,
            String journalExcerpt
    ) {}

    public record HeatmapResponse(
            String subjectFilter,
            LocalDate from,
            LocalDate to,
            LocalDate today,
            int activeDays,
            int totalDeepBlocks,
            int totalPassiveBlocks,
            List<?> phases,
            List<HeatmapDayCell> days
    ) {}

    public record DailyTrendPoint(
            LocalDate date,
            int deepBlocks,
            int fsrsReviewed,
            double recallRate,
            Short moodScore,
            Short energyScore
    ) {}

    public record WeeklyInsights(
            LocalDate from,
            LocalDate to,
            int deepBlocks,
            int passiveBlocks,
            int totalFsrsReviews,
            double weeklyRecallRate,
            Map<String, Integer> subjectMinutes,
            List<DailyTrendPoint> dailyTrend
    ) {}
}
