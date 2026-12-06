package ml.astraschool.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.junit.jupiter.api.Test;

class GradingFormulaTest {
    @Test
    void compositionHasDoubleWeightComparedWithClasswork() {
        BigDecimal result = GradingFormula.quarterlySubjectAverage(
                new BigDecimal("12"), new BigDecimal("15"),
                BigDecimal.ONE, new BigDecimal("2"), 2, RoundingMode.HALF_UP);
        assertEquals(new BigDecimal("14.00"), result);
    }

    @Test
    void annualAverageUsesOnlyAvailableTrimesters() {
        BigDecimal result = GradingFormula.annualAverage(
                List.of(new BigDecimal("12.00"), new BigDecimal("14.00")),
                2, RoundingMode.HALF_UP);
        assertEquals(new BigDecimal("13.00"), result);
    }

    @Test
    void annualAverageDoesNotTreatMissingThirdTrimesterAsZero() {
        BigDecimal result = GradingFormula.annualAverage(
                List.of(new BigDecimal("15.00"), new BigDecimal("13.00")),
                2, RoundingMode.HALF_UP);
        assertEquals(new BigDecimal("14.00"), result);
    }

    @Test
    void annualAverageSupportsOnlyOnePublishedTrimester() {
        BigDecimal result = GradingFormula.annualAverage(
                List.of(new BigDecimal("11.50")), 2, RoundingMode.HALF_UP);
        assertEquals(new BigDecimal("11.50"), result);
    }

    @Test
    void annualAverageSupportsAllThreePublishedTrimesters() {
        BigDecimal result = GradingFormula.annualAverage(
                List.of(new BigDecimal("12.00"), new BigDecimal("14.00"), new BigDecimal("16.00")),
                2, RoundingMode.HALF_UP);
        assertEquals(new BigDecimal("14.00"), result);
    }

    @Test
    void weightedAverageIsUnavailableWhenNoSubjectCanBeCounted() {
        assertEquals(null, GradingFormula.weightedGeneralAverage(
                BigDecimal.ZERO, BigDecimal.ZERO, 2, RoundingMode.HALF_UP));
    }

    @Test
    void weightedAverageUsesOnlySubjectsWithCompleteAverages() {
        BigDecimal result = GradingFormula.weightedGeneralAverage(
                new BigDecimal("42.00"), new BigDecimal("3.00"), 2, RoundingMode.HALF_UP);
        assertEquals(new BigDecimal("14.00"), result);
    }
}
