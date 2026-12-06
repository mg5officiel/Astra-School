package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AnnualDecisionProposalRequest(
        @NotBlank String outcome,
        @NotBlank @Size(max = 4000) String councilComment
) {}
