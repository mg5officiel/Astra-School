package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record SchoolPeriodRequest(
        @NotNull UUID academicYearId,
        @NotBlank @Size(max = 30) String code,
        @NotBlank @Size(max = 100) String label,
        @NotBlank @Pattern(regexp = "TRIMESTER|SEMESTER|CUSTOM") String periodType,
        @NotNull @Positive Integer sequenceNumber,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate
) {}
