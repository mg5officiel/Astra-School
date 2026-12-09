package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

public record AnnualDecisionPolicyRequest(
        @NotNull UUID academicYearId,
        @NotNull UUID classLevelId,
        @NotNull @DecimalMin("0.01") BigDecimal passThreshold,
        @NotNull @DecimalMin("0.00") BigDecimal repeatMinimum,
        @NotNull @DecimalMin("0.01") BigDecimal appreciationVeryGood,
        @NotNull @DecimalMin("0.01") BigDecimal appreciationGood,
        @NotNull @DecimalMin("0.01") BigDecimal appreciationFairlyGood,
        @NotNull @DecimalMin("0.01") BigDecimal appreciationPassable,
        @NotNull @DecimalMin("0.00") BigDecimal appreciationWeak,
        @NotNull @jakarta.validation.constraints.Min(0) @jakarta.validation.constraints.Max(10) Integer maxTotalRepeats,
        @NotNull @jakarta.validation.constraints.Min(0) @jakarta.validation.constraints.Max(10) Integer maxRepeatsSameLevel
) {}
