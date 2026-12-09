package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ExamAttendanceRequest(
        @NotBlank String status,
        @Size(max = 1000) String note
) {}
