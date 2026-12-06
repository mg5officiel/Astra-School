package ml.astraschool.dto.students;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EnrollmentCancellationRequest(
        @NotBlank @Size(max = 1000) String reason
) {}
