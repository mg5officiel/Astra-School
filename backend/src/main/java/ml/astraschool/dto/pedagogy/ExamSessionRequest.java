package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record ExamSessionRequest(
        @NotNull UUID assessmentId,
        @NotNull UUID roomId,
        @NotNull LocalTime startTime,
        @NotNull LocalTime endTime,
        @Size(max = 2000) String instructions,
        @NotEmpty List<UUID> supervisorIds
) {}
