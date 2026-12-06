package ml.astraschool.dto.attendance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DisciplineReviewRequest(
        @NotBlank String status,
        @NotBlank @Size(max = 2000) String comment
) {}
