package ml.astraschool.dto.students;

import java.time.LocalDate;
import java.util.UUID;

public record EnrollmentSummary(
        UUID id, UUID studentId, String studentNumber, String firstName, String lastName,
        UUID academicYearId, String academicYearLabel, UUID schoolClassId, String className,
        String studentStatus, LocalDate enrollmentDate, String enrollmentNumber,
        String enrollmentStatus, String previousSchool, String notes
) {}
