package ml.astraschool.dto.pedagogy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record AssessmentSummary(
        UUID id,
        UUID teacherAssignmentId,
        UUID academicYearId,
        UUID schoolClassId,
        String className,
        UUID subjectId,
        String subjectName,
        UUID teacherUserId,
        UUID schoolPeriodId,
        String periodLabel,
        String title,
        String assessmentType,
        LocalDate assessmentDate,
        BigDecimal maxScore,
        BigDecimal coefficient,
        String status
) {}
