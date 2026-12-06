package ml.astraschool.dto.pedagogy;

import java.time.LocalDate;
import java.util.UUID;

public record AcademicYearSummary(
        UUID id,
        String label,
        LocalDate startDate,
        LocalDate endDate,
        boolean active,
        String status
) {}
