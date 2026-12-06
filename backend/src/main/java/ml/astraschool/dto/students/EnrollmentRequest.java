package ml.astraschool.dto.students;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record EnrollmentRequest(
        @NotNull UUID studentId,
        @NotNull UUID academicYearId,
        @NotNull UUID schoolClassId,
        @NotBlank @Pattern(regexp = "REGULIER|NON_REGULIER") String studentStatus,
        @NotBlank @Size(max = 50) String enrollmentNumber,
        LocalDate enrollmentDate,
        @Size(max = 180) String previousSchool,
        @Size(max = 2000) String notes
) {}
