package ml.astraschool.dto.pedagogy;

import java.math.BigDecimal;
import java.util.UUID;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record GradingPolicyRequest(
        @NotNull UUID academicYearId,
        @NotNull @DecimalMin(value = "0.01") BigDecimal gradeScale,
        @NotNull @Min(0) @Max(4) Integer roundingScale,
        @NotNull @Pattern(regexp = "HALF_UP|HALF_EVEN|DOWN") String roundingMode,
        @NotNull @Pattern(regexp = "EXCLUDE|BLOCK_PUBLICATION") String missingGradePolicy,
        @NotNull @Min(1) @Max(100) Integer minimumSubjectCount,
        @NotNull @DecimalMin(value = "0.01") BigDecimal classworkWeight,
        @NotNull @DecimalMin(value = "0.01") BigDecimal compositionWeight
) {}
