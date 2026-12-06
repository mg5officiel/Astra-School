package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record AcademicYearStatusRequest(
        @NotBlank @Pattern(regexp = "OPEN|CLOSED") String status
) {}
