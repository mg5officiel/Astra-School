package ml.astraschool.dto.attendance;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record AttendanceRequest(
        @NotNull UUID enrollmentId,
        @NotNull LocalDate attendanceDate,
        @NotNull String session,
        @NotNull String status,
        Integer lateMinutes,
        boolean justified,
        @Size(max = 2000) String justification
) {}
