package ml.astraschool.dto.students;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GuardianLinkUpdateRequest(
        @NotBlank @Size(max = 60) String relationship,
        boolean primary,
        boolean receivesNotifications
) {}
