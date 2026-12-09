package ml.astraschool.service;

import java.time.LocalTime;

public final class TimetableRules {
    private TimetableRules() {}

    public static boolean isValidWeekday(int weekday) {
        return weekday >= 1 && weekday <= 6;
    }

    public static boolean hasValidTimeRange(LocalTime start, LocalTime end) {
        return start != null && end != null && end.isAfter(start);
    }
}
