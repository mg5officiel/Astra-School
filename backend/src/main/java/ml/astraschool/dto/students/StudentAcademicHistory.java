package ml.astraschool.dto.students;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record StudentAcademicHistory(
        UUID studentId,
        String studentNumber,
        String firstName,
        String lastName,
        List<YearRecord> enrollments
) {
    public record YearRecord(
            UUID enrollmentId, UUID academicYearId, String academicYearLabel,
            String className, String studentStatus, String enrollmentStatus,
            LocalDate enrollmentDate, String enrollmentNumber, String previousSchool,
            List<ClassChange> classChanges
    ) {}
    public record ClassChange(
            UUID id, String fromClass, String toClass, String reason, String changedBy,
            java.time.OffsetDateTime changedAt
    ) {}
}
