package ml.astraschool.dto.attendance;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record DisciplineIncidentSummary(
        UUID id,
        UUID enrollmentId,
        String studentNumber,
        String firstName,
        String lastName,
        LocalDate incidentDate,
        String incidentType,
        String description,
        String measureTaken,
        LocalDate startDate,
        LocalDate endDate,
        boolean guardianNotified,
        String status,
        OffsetDateTime recordedAt,
        String reviewComment
) {}
