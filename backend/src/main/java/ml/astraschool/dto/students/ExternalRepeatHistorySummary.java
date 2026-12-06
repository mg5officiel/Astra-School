package ml.astraschool.dto.students;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ExternalRepeatHistorySummary(
        UUID id,
        UUID classLevelId,
        String classLevelCode,
        String classLevelLabel,
        String schoolYearLabel,
        String previousSchool,
        String notes,
        String recordedBy,
        OffsetDateTime recordedAt,
        boolean voided,
        String voidReason,
        String voidedBy,
        OffsetDateTime voidedAt
) {}
