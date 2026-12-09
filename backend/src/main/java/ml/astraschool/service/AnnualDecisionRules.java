package ml.astraschool.service;

import java.math.BigDecimal;

public final class AnnualDecisionRules {
    private AnnualDecisionRules() {}

    public static String recommendation(String classLevelCode, BigDecimal averageOnTwenty,
                                        BigDecimal passThreshold, BigDecimal repeatMinimum) {
        if ("10E".equals(classLevelCode) || "11E".equals(classLevelCode)) {
            if (averageOnTwenty.compareTo(passThreshold) >= 0) return "PASS";
            if (averageOnTwenty.compareTo(repeatMinimum) >= 0) return "REPEAT";
            return "EXCLUSION_PROPOSED";
        }
        if ("12E".equals(classLevelCode)) {
            if (averageOnTwenty.compareTo(passThreshold) >= 0) return "PENDING_COUNCIL";
            if (averageOnTwenty.compareTo(repeatMinimum) >= 0) return "REPEAT";
            return "EXCLUSION_PROPOSED";
        }
        return "PENDING_COUNCIL";
    }

    public static String appreciation(BigDecimal average, BigDecimal veryGood, BigDecimal good,
                                      BigDecimal fairlyGood, BigDecimal passable, BigDecimal weak) {
        if (average.compareTo(veryGood) >= 0) return "Très bien";
        if (average.compareTo(good) >= 0) return "Bien";
        if (average.compareTo(fairlyGood) >= 0) return "Assez bien";
        if (average.compareTo(passable) >= 0) return "Passable";
        if (average.compareTo(weak) >= 0) return "Insuffisant";
        return "Très insuffisant";
    }
}
