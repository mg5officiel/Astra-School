package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

public record SubjectCoefficientRequest(
        @NotNull UUID academicYearId,
        @NotNull UUID schoolClassId,
        @NotNull UUID subjectId,
        @NotNull @DecimalMin(value = "0.01") BigDecimal coefficient
) {}
