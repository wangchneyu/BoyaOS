package com.kaoyan.boya.service;

import com.kaoyan.boya.mapper.*;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class ExportService {
    private final AppSettingMapper settingMapper;
    private final StudyPhaseConfigMapper phaseMapper;
    private final FocusSessionLogMapper focusMapper;
    private final DailyHabitLogMapper habitMapper;
    private final DailyJournalMapper journalMapper;
    private final RootFamilyMapper rootMapper;
    private final FsrsCardMapper cardMapper;
    private final FsrsReviewLogMapper reviewLogMapper;
    private final KnowledgeNodeMapper knowledgeNodeMapper;
    private final KnowledgeEdgeMapper knowledgeEdgeMapper;

    public ExportService(
            AppSettingMapper settingMapper,
            StudyPhaseConfigMapper phaseMapper,
            FocusSessionLogMapper focusMapper,
            DailyHabitLogMapper habitMapper,
            DailyJournalMapper journalMapper,
            RootFamilyMapper rootMapper,
            FsrsCardMapper cardMapper,
            FsrsReviewLogMapper reviewLogMapper,
            KnowledgeNodeMapper knowledgeNodeMapper,
            KnowledgeEdgeMapper knowledgeEdgeMapper) {
        this.settingMapper = settingMapper;
        this.phaseMapper = phaseMapper;
        this.focusMapper = focusMapper;
        this.habitMapper = habitMapper;
        this.journalMapper = journalMapper;
        this.rootMapper = rootMapper;
        this.cardMapper = cardMapper;
        this.reviewLogMapper = reviewLogMapper;
        this.knowledgeNodeMapper = knowledgeNodeMapper;
        this.knowledgeEdgeMapper = knowledgeEdgeMapper;
    }

    public Map<String, Object> exportFullSnapshot() {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("exportedAt", OffsetDateTime.now());
        snapshot.put("app", "筑塔 · BoyaOS");
        snapshot.put("settings", settingMapper.selectById(1L));
        snapshot.put("phases", phaseMapper.selectList(null));
        snapshot.put("focusSessions", focusMapper.selectList(null));
        snapshot.put("dailyHabits", habitMapper.selectList(null));
        snapshot.put("dailyJournals", journalMapper.selectList(null));
        snapshot.put("rootFamilies", rootMapper.selectList(null));
        snapshot.put("fsrsCards", cardMapper.selectList(null));
        snapshot.put("fsrsReviewLogs", reviewLogMapper.selectList(null));
        snapshot.put("knowledgeNodes", knowledgeNodeMapper.selectList(null));
        snapshot.put("knowledgeEdges", knowledgeEdgeMapper.selectList(null));
        return snapshot;
    }
}
