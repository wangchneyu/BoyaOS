package com.kaoyan.boya.common;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * 统一学习日时钟：以凌晨 04:00 作为日界线（00:00-03:59 归入前一学习日）。
 */
public final class StudyDayClock {
    public static final int CUTOFF_HOUR = 4;
    public static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");

    private StudyDayClock() {
    }

    public static LocalDate today() {
        return toStudyDate(OffsetDateTime.now(DEFAULT_ZONE));
    }

    public static LocalDate toStudyDate(OffsetDateTime dateTime) {
        return dateTime.atZoneSameInstant(DEFAULT_ZONE).minusHours(CUTOFF_HOUR).toLocalDate();
    }

    public static LocalDate toStudyDate(Instant instant) {
        return instant.atZone(DEFAULT_ZONE).minusHours(CUTOFF_HOUR).toLocalDate();
    }

    public static Instant startOfStudyDay(LocalDate studyDate) {
        return studyDate.atTime(CUTOFF_HOUR, 0).atZone(DEFAULT_ZONE).toInstant();
    }

    public static Instant endOfStudyDay(LocalDate studyDate) {
        return studyDate.plusDays(1).atTime(CUTOFF_HOUR, 0).atZone(DEFAULT_ZONE).toInstant();
    }
}
