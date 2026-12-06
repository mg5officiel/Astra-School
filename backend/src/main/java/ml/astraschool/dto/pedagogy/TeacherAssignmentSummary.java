package ml.astraschool.dto.pedagogy;

import java.math.BigDecimal;
import java.util.UUID;

public record TeacherAssignmentSummary(
        UUID id,
        UUID academicYearId,
        UUID schoolClassId,
        String className,
        UUID subjectId,
        String subjectName,
        UUID teacherUserId,
        String teacherName,
        BigDecimal weeklyHours,
        boolean active
) {}
