package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record AcademicYearRequest(
        @NotBlank @Size(max = 20) String label,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate
) {}
