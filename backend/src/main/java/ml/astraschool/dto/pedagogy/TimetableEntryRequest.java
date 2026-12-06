package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalTime;
import java.util.UUID;

public record TimetableEntryRequest(
        @NotNull UUID teacherAssignmentId,
        UUID roomId,
        @NotNull @Min(1) @Max(6) Integer weekday,
        @NotNull LocalTime startTime,
        @NotNull LocalTime endTime
) {}
