package ml.astraschool.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class AnnualDecisionRulesTest {
    private static final BigDecimal PASS = new BigDecimal("10");
    private static final BigDecimal REPEAT = new BigDecimal("7");

    @Test
    void tenthAndEleventhUseConfiguredPromotionThresholds() {
        assertEquals("PASS", AnnualDecisionRules.recommendation("10E",
                new BigDecimal("10"), PASS, REPEAT));
        assertEquals("REPEAT", AnnualDecisionRules.recommendation("11E",
                new BigDecimal("9.99"), PASS, REPEAT));
        assertEquals("EXCLUSION_PROPOSED", AnnualDecisionRules.recommendation("10E",
                new BigDecimal("6.99"), PASS, REPEAT));
    }

    @Test
    void terminalLevelAlwaysRequiresCouncilReview() {
        assertEquals("PENDING_COUNCIL", AnnualDecisionRules.recommendation("12E",
                new BigDecimal("18"), PASS, REPEAT));
        assertEquals("REPEAT", AnnualDecisionRules.recommendation("12E",
                new BigDecimal("9"), PASS, REPEAT));
        assertEquals("EXCLUSION_PROPOSED", AnnualDecisionRules.recommendation("12E",
                new BigDecimal("6"), PASS, REPEAT));
    }

    @Test
    void appreciationUsesConfiguredBands() {
        assertEquals("Très bien", AnnualDecisionRules.appreciation(new BigDecimal("17"),
                new BigDecimal("16"), new BigDecimal("14"), new BigDecimal("12"),
                new BigDecimal("10"), new BigDecimal("7")));
        assertEquals("Passable", AnnualDecisionRules.appreciation(new BigDecimal("10"),
                new BigDecimal("16"), new BigDecimal("14"), new BigDecimal("12"),
                new BigDecimal("10"), new BigDecimal("7")));
        assertEquals("Très insuffisant", AnnualDecisionRules.appreciation(new BigDecimal("6"),
                new BigDecimal("16"), new BigDecimal("14"), new BigDecimal("12"),
                new BigDecimal("10"), new BigDecimal("7")));
    }
}
