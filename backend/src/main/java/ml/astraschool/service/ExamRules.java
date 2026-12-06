package ml.astraschool.service;

import java.time.LocalTime;
import java.util.Set;

public final class ExamRules {
    private static final Set<String> PLANIFIABLE_TYPES = Set.of("COMPOSITION", "EXAMEN_BLANC");
    private static final Set<String> ATTENDANCE_STATUSES = Set.of("PRESENT", "ABSENT", "LATE", "EXCUSED");

    private ExamRules() {}

    public static boolean isPlanifiableType(String type) {
        return type != null && PLANIFIABLE_TYPES.contains(type);
    }

    public static boolean isAttendanceStatus(String status) {
        return status != null && ATTENDANCE_STATUSES.contains(status);
    }

    public static boolean hasValidTimeRange(LocalTime start, LocalTime end) {
        return start != null && end != null && end.isAfter(start);
    }
}
