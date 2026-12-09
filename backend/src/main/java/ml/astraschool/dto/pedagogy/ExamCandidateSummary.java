package ml.astraschool.dto.pedagogy;

import java.util.UUID;

public record ExamCandidateSummary(
        UUID enrollmentId,
        String enrollmentNumber,
        String studentNumber,
        String firstName,
        String lastName,
        String attendanceStatus,
        String attendanceNote
) {}
