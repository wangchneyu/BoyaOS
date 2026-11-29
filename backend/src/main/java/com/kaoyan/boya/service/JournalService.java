package com.kaoyan.boya.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class JournalService {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final DailyJournalMapper journalMapper;
    private final FocusSessionLogMapper focusMapper;
    private final FsrsReviewLogMapper reviewLogMapper;
    private final DailyHabitLogMapper habitMapper;

    public JournalService(
            DailyJournalMapper journalMapper,
            FocusSessionLogMapper focusMapper,
            FsrsReviewLogMapper reviewLogMapper,
            DailyHabitLogMapper habitMapper) {
        this.journalMapper = journalMapper;
        this.focusMapper = focusMapper;
        this.reviewLogMapper = reviewLogMapper;
        this.habitMapper = habitMapper;
    }

    public JournalView getJournal(LocalDate date) {
        LocalDate target = date != null ? date : StudyDayClock.today();
        DailyJournal journal = journalMapper.selectOne(new LambdaQueryWrapper<DailyJournal>()
                .eq(DailyJournal::getEntryDate, target));
        ObjectNode liveSnapshot = buildSnapshotForDate(target);
        return new JournalView(target, journal, liveSnapshot);
    }

    @Transactional
    public JournalView saveJournal(LocalDate date, SaveJournalReq req) {
        LocalDate target = date != null ? date : StudyDayClock.today();
        DailyJournal journal = journalMapper.selectOne(new LambdaQueryWrapper<DailyJournal>()
                .eq(DailyJournal::getEntryDate, target));
        ObjectNode snapshot = buildSnapshotForDate(target);

        if (journal == null) {
            journal = new DailyJournal();
            journal.setEntryDate(target);
            journal.setTitle(req.title() != null ? req.title().trim() : "");
            journal.setContent(req.content() != null ? req.content() : "");
            journal.setMoodScore(req.moodScore());
            journal.setEnergyScore(req.energyScore());
            journal.setStudySnapshot(snapshot);
            journal.setDietPayload(req.dietPayload() != null ? req.dietPayload() : MAPPER.createObjectNode());
            journal.setUpdatedAt(OffsetDateTime.now());
            journalMapper.insert(journal);
        } else {
            if (req.title() != null) journal.setTitle(req.title().trim());
            if (req.content() != null) journal.setContent(req.content());
            if (req.moodScore() != null) journal.setMoodScore(req.moodScore());
            if (req.energyScore() != null) journal.setEnergyScore(req.energyScore());
            if (req.dietPayload() != null) journal.setDietPayload(req.dietPayload());
            journal.setStudySnapshot(snapshot);
            journal.setUpdatedAt(OffsetDateTime.now());
            journalMapper.updateById(journal);
        }
        return new JournalView(target, journal, snapshot);
    }

    @Transactional
    public JournalView syncSnapshot(LocalDate date) {
        LocalDate target = date != null ? date : StudyDayClock.today();
        DailyJournal journal = journalMapper.selectOne(new LambdaQueryWrapper<DailyJournal>()
                .eq(DailyJournal::getEntryDate, target));
        ObjectNode snapshot = buildSnapshotForDate(target);
        if (journal != null) {
            journal.setStudySnapshot(snapshot);
            journal.setUpdatedAt(OffsetDateTime.now());
            journalMapper.updateById(journal);
        }
        return new JournalView(target, journal, snapshot);
    }

    public List<JournalCalendarItem> listMonthCalendar(String monthStr) {
        YearMonth ym = (monthStr == null || monthStr.isBlank())
                ? YearMonth.from(StudyDayClock.today())
                : YearMonth.parse(monthStr);
        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();

        return journalMapper.selectList(new LambdaQueryWrapper<DailyJournal>()
                        .ge(DailyJournal::getEntryDate, from)
                        .le(DailyJournal::getEntryDate, to)
                        .orderByDesc(DailyJournal::getEntryDate))
                .stream()
                .map(j -> new JournalCalendarItem(
                        j.getEntryDate(),
                        j.getTitle(),
                        j.getMoodScore(),
                        j.getEnergyScore(),
                        j.getContent() != null && !j.getContent().isBlank(),
                        j.getContent() == null ? "" : j.getContent().strip().substring(0, Math.min(40, j.getContent().strip().length()))
                ))
                .toList();
    }

    public ObjectNode buildSnapshotForDate(LocalDate date) {
        List<FocusSessionLog> sessions = focusMapper.selectList(new LambdaQueryWrapper<FocusSessionLog>()
                .eq(FocusSessionLog::getStudyDate, date)
                .eq(FocusSessionLog::getStatus, "COMPLETED"));

        int deep = 0;
        int passive = 0;
        int restCompleted = 0;
        int totalMinutes = 0;
        Map<String, Integer> subjects = new LinkedHashMap<>();
        for (FocusSessionLog s : sessions) {
            if ("DEEP_OUTPUT".equals(s.getQualityMode())) deep++;
            else passive++;
            if (Boolean.TRUE.equals(s.getRestCompleted())) restCompleted++;
            totalMinutes += s.getDurationMinutes();
            subjects.merge(s.getSubject(), 1, Integer::sum);
        }

        OffsetDateTime start = OffsetDateTime.ofInstant(StudyDayClock.startOfStudyDay(date), StudyDayClock.DEFAULT_ZONE);
        OffsetDateTime end = OffsetDateTime.ofInstant(StudyDayClock.endOfStudyDay(date), StudyDayClock.DEFAULT_ZONE);
        List<FsrsReviewLog> reviews = reviewLogMapper.selectList(new LambdaQueryWrapper<FsrsReviewLog>()
                .ge(FsrsReviewLog::getReviewedAt, start)
                .lt(FsrsReviewLog::getReviewedAt, end));

        int fsrsReviewed = reviews.size();
        double recallRate = fsrsReviewed == 0 ? 0.0
                : Math.round((reviews.stream().filter(r -> r.getRating() >= 3).count() / (double) fsrsReviewed) * 100.0) / 100.0;

        DailyHabitLog habit = habitMapper.selectOne(new LambdaQueryWrapper<DailyHabitLog>()
                .eq(DailyHabitLog::getStudyDate, date));
        boolean brainDump = habit != null && Boolean.TRUE.equals(habit.getBrainDumpDone());
        int replays = habit != null && habit.getNeuralReplayCount() != null ? habit.getNeuralReplayCount() : 0;
        int enSeconds = habit != null && habit.getEnglishStudySeconds() != null ? habit.getEnglishStudySeconds() : 0;

        int level = FocusHeatmapService.computeHeatmapLevel("ALL", deep, passive, restCompleted, fsrsReviewed, brainDump);

        ObjectNode node = MAPPER.createObjectNode();
        node.put("deepBlocks", deep);
        node.put("passiveBlocks", passive);
        node.put("totalMinutes", totalMinutes);
        node.set("subjects", MAPPER.valueToTree(subjects));
        node.put("fsrsReviewed", fsrsReviewed);
        node.put("recallRate", recallRate);
        node.put("neuralReplays", replays);
        node.put("englishStudyMinutes", Math.round(enSeconds / 60.0));
        node.put("brainDumpDone", brainDump);
        node.put("heatmapLevel", level);
        return node;
    }

    public record SaveJournalReq(
            String title,
            String content,
            Short moodScore,
            Short energyScore,
            JsonNode dietPayload
    ) {}

    public record JournalView(
            LocalDate date,
            DailyJournal entry,
            JsonNode liveSnapshot
    ) {}

    public record JournalCalendarItem(
            LocalDate date,
            String title,
            Short moodScore,
            Short energyScore,
            boolean hasContent,
            String excerpt
    ) {}
}
