package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record SchoolClassCreateRequest(
        @NotNull UUID academicYearId,
        @NotNull UUID classLevelId,
        UUID seriesId,
        @NotBlank @Size(max = 100) String name,
        @Positive @Max(32767) Integer capacity
) {}
