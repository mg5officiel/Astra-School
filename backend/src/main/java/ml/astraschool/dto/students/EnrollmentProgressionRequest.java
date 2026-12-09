package ml.astraschool.dto.students;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record EnrollmentProgressionRequest(
        @NotNull UUID targetAcademicYearId,
        @NotNull UUID targetClassId,
        @NotBlank @Size(max = 50) String enrollmentNumber,
        LocalDate enrollmentDate
) {}
