package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AnnualDecisionReviewRequest(
        @NotBlank String status,
        @NotBlank @Size(max = 2000) String comment
) {}
