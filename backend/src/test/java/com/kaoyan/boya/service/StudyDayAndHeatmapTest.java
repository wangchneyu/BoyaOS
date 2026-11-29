package com.kaoyan.boya.service;

import com.kaoyan.boya.common.StudyDayClock;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class StudyDayAndHeatmapTest {

    @Test
    void studyDayCutoffAtFourAm() {
        OffsetDateTime beforeCutoff = OffsetDateTime.of(2026, 12, 1, 3, 59, 0, 0, ZoneOffset.ofHours(8));
        OffsetDateTime afterCutoff = OffsetDateTime.of(2026, 12, 1, 4, 0, 0, 0, ZoneOffset.ofHours(8));

        assertEquals(LocalDate.of(2026, 11, 30), StudyDayClock.toStudyDate(beforeCutoff));
        assertEquals(LocalDate.of(2026, 12, 1), StudyDayClock.toStudyDate(afterCutoff));
    }

    @Test
    void passiveBlocksCapAtLevelTwoWhileDeepOutputReachesLevelFour() {
        int passiveOnly = FocusHeatmapService.computeHeatmapLevel("ALL", 0, 4, 4, 20, true);
        assertEquals(2, passiveOnly, "Pure PASSIVE_WATCH must cap at level 2");

        int deepOutputHigh = FocusHeatmapService.computeHeatmapLevel("ALL", 3, 0, 2, 15, true);
        assertEquals(4, deepOutputHigh, "3+ DEEP_OUTPUT with recovery/habits should reach level 4");

        int idle = FocusHeatmapService.computeHeatmapLevel("ALL", 0, 0, 0, 0, false);
        assertEquals(0, idle);
    }
}
