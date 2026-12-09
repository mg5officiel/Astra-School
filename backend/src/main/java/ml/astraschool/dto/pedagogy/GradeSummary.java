package ml.astraschool.dto.pedagogy;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record GradeSummary(
        UUID enrollmentId,
        String studentNumber,
        String firstName,
        String lastName,
        UUID gradeId,
        BigDecimal score,
        String status,
        String comment,
        OffsetDateTime enteredAt,
        OffsetDateTime reviewedAt
) {}
