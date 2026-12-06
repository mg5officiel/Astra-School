package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record AssessmentRequest(
        @NotNull UUID teacherAssignmentId,
        @NotNull UUID schoolPeriodId,
        @NotBlank @Size(max = 180) String title,
        @NotBlank @Pattern(regexp = "INTERROGATION|DEVOIR|COMPOSITION|EXAMEN_BLANC|AUTRE")
        String assessmentType,
        @NotNull LocalDate assessmentDate,
        @NotNull @DecimalMin(value = "0.01") BigDecimal maxScore,
        @NotNull @DecimalMin(value = "0.01") BigDecimal coefficient
) {}
