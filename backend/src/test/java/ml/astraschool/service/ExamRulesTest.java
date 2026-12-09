package ml.astraschool.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class ExamRulesTest {
    @Test
    void onlyCompositionsAndMockExamsCanBeScheduled() {
        assertTrue(ExamRules.isPlanifiableType("COMPOSITION"));
        assertTrue(ExamRules.isPlanifiableType("EXAMEN_BLANC"));
        assertFalse(ExamRules.isPlanifiableType("DEVOIR"));
        assertFalse(ExamRules.isPlanifiableType(null));
    }

    @Test
    void validatesCandidateAttendanceStatuses() {
        assertTrue(ExamRules.isAttendanceStatus("PRESENT"));
        assertTrue(ExamRules.isAttendanceStatus("ABSENT"));
        assertTrue(ExamRules.isAttendanceStatus("LATE"));
        assertTrue(ExamRules.isAttendanceStatus("EXCUSED"));
        assertFalse(ExamRules.isAttendanceStatus("REGISTERED"));
        assertFalse(ExamRules.isAttendanceStatus("UNKNOWN"));
    }

    @Test
    void requiresEndTimeAfterStartTime() {
        assertTrue(ExamRules.hasValidTimeRange(
                LocalTime.of(8, 0), LocalTime.of(10, 0)));
        assertFalse(ExamRules.hasValidTimeRange(
                LocalTime.of(8, 0), LocalTime.of(8, 0)));
        assertFalse(ExamRules.hasValidTimeRange(
                LocalTime.of(10, 0), LocalTime.of(8, 0)));
    }
}
