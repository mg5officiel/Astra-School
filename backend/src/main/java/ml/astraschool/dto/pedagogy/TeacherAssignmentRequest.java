package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.UUID;

public record TeacherAssignmentRequest(
        @NotNull UUID academicYearId,
        @NotNull UUID schoolClassId,
        @NotNull UUID subjectId,
        @NotNull UUID teacherUserId,
        @Positive BigDecimal weeklyHours
) {}
