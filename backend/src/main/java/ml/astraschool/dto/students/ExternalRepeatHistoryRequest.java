package ml.astraschool.dto.students;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record ExternalRepeatHistoryRequest(
        @NotNull UUID classLevelId,
        @NotBlank @Size(max = 30) String schoolYearLabel,
        @NotBlank @Size(max = 180) String previousSchool,
        @Size(max = 1000) String notes
) {}
