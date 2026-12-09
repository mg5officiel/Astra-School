package ml.astraschool.dto.pedagogy;

import java.math.BigDecimal;
import java.util.UUID;

public record SubjectCoefficientSummary(
        UUID id,
        UUID academicYearId,
        UUID schoolClassId,
        String className,
        UUID subjectId,
        String subjectCode,
        String subjectName,
        BigDecimal coefficient,
        boolean active
) {}
