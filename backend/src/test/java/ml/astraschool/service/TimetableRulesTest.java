package ml.astraschool.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class TimetableRulesTest {
    @Test
    void acceptsSchoolDaysFromMondayToSaturday() {
        for (int day = 1; day <= 6; day++) {
            assertTrue(TimetableRules.isValidWeekday(day));
        }
    }

    @Test
    void rejectsSundayAndInvalidWeekdays() {
        assertFalse(TimetableRules.isValidWeekday(0));
        assertFalse(TimetableRules.isValidWeekday(7));
    }

    @Test
    void requiresEndTimeAfterStartTime() {
        assertTrue(TimetableRules.hasValidTimeRange(
                LocalTime.of(8, 0), LocalTime.of(9, 0)));
        assertFalse(TimetableRules.hasValidTimeRange(
                LocalTime.of(9, 0), LocalTime.of(9, 0)));
        assertFalse(TimetableRules.hasValidTimeRange(
                LocalTime.of(10, 0), LocalTime.of(9, 0)));
    }
}
