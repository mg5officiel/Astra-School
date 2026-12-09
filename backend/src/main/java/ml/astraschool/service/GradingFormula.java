package ml.astraschool.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

public final class GradingFormula {
    private GradingFormula() {}

    public static BigDecimal quarterlySubjectAverage(
            BigDecimal classworkAverage,
            BigDecimal compositionAverage,
            BigDecimal classworkWeight,
            BigDecimal compositionWeight,
            int scale,
            RoundingMode roundingMode) {
        Objects.requireNonNull(classworkAverage, "La moyenne de classe est obligatoire.");
        Objects.requireNonNull(compositionAverage, "La note de composition est obligatoire.");
        BigDecimal totalWeight = classworkWeight.add(compositionWeight);
        return classworkAverage.multiply(classworkWeight)
                .add(compositionAverage.multiply(compositionWeight))
                .divide(totalWeight, scale, roundingMode);
    }

    public static BigDecimal weightedGeneralAverage(
            BigDecimal weightedTotal,
            BigDecimal coefficientTotal,
            int scale,
            RoundingMode roundingMode) {
        Objects.requireNonNull(weightedTotal, "Le total pondéré est obligatoire.");
        Objects.requireNonNull(coefficientTotal, "Le total des coefficients est obligatoire.");
        if (coefficientTotal.signum() <= 0) return null;
        return weightedTotal.divide(coefficientTotal, scale, roundingMode);
    }

    public static BigDecimal annualAverage(
            List<BigDecimal> availableTrimesterAverages,
            int scale,
            RoundingMode roundingMode) {
        List<BigDecimal> available = availableTrimesterAverages.stream()
                .filter(Objects::nonNull)
                .toList();
        if (available.isEmpty()) {
            throw new IllegalArgumentException("Aucune moyenne trimestrielle disponible.");
        }
        BigDecimal sum = available.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(available.size()), scale, roundingMode);
    }
}
