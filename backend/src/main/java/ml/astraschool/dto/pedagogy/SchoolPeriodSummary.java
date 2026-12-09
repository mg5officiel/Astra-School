package ml.astraschool.dto.pedagogy;

import java.time.LocalDate;
import java.util.UUID;

public record SchoolPeriodSummary(
        UUID id,
        UUID academicYearId,
        String code,
        String label,
        String periodType,
        int sequenceNumber,
        LocalDate startDate,
        LocalDate endDate,
        String status
) {}
