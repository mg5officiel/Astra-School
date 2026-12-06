package ml.astraschool.dto.students;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record StudentUpdateRequest(
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        LocalDate dateOfBirth,
        @Size(max = 160) String placeOfBirth,
        @Size(max = 20) String gender,
        @Size(max = 80) String nationality,
        String address,
        @Size(max = 40) String phone,
        @Email @Size(max = 180) String email
) {}
