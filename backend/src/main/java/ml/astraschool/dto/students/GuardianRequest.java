package ml.astraschool.dto.students;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GuardianRequest(
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @NotBlank @Size(max = 60) String relationship,
        @NotBlank @Size(max = 40) String phone,
        @Email @Size(max = 180) String email,
        @Size(max = 500) String address,
        @Size(max = 120) String profession,
        boolean primary,
        boolean receivesNotifications
) {}
