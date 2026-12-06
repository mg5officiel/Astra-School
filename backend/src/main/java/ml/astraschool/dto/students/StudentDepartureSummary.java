package ml.astraschool.dto.students;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record StudentDepartureSummary(
        UUID id,
        UUID studentId,
        String studentNumber,
        String studentName,
        UUID enrollmentId,
        String academicYear,
        String eventType,
        String reason,
        String destinationSchool,
        LocalDate effectiveDate,
        String recordedBy,
        OffsetDateTime recordedAt
) {}
