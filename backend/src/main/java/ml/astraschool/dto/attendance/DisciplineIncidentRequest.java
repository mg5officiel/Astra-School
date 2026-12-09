package ml.astraschool.dto.attendance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record DisciplineIncidentRequest(
        @NotNull UUID enrollmentId,
        @NotNull LocalDate incidentDate,
        @NotBlank String incidentType,
        @NotBlank @Size(max = 4000) String description,
        @Size(max = 2000) String measureTaken,
        LocalDate startDate,
        LocalDate endDate,
        boolean guardianNotified,
        @Size(max = 1000) String guardianNotificationNote
) {}
