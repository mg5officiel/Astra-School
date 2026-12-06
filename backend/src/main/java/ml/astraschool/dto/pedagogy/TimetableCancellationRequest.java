package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TimetableCancellationRequest(
        @NotBlank @Size(max = 1000) String reason
) {}
