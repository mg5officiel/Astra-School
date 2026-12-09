package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record GradeReviewRequest(
        @NotBlank @Pattern(regexp = "VALIDATED|REJECTED") String status,
        @Size(max = 2000) String comment
) {}
