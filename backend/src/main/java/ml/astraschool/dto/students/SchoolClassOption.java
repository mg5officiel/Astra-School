package ml.astraschool.dto.students;

import java.util.UUID;

public record SchoolClassOption(
        UUID id,
        UUID academicYearId,
        String name,
        String classLevelCode,
        String classLevelLabel,
        int displayOrder,
        String seriesCode,
        String seriesLabel,
        Integer capacity,
        int activeEnrollmentCount
) {}
