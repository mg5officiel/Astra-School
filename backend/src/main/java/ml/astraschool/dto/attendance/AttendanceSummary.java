package ml.astraschool.dto.attendance;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record AttendanceSummary(
        UUID id,
        UUID enrollmentId,
        String studentNumber,
        String firstName,
        String lastName,
        LocalDate attendanceDate,
        String session,
        String status,
        Integer lateMinutes,
        boolean justified,
        String justification,
        OffsetDateTime recordedAt
) {}
