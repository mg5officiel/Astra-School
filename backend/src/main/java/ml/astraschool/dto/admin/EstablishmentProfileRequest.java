package ml.astraschool.dto.admin;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;

public record EstablishmentProfileRequest(
        @NotBlank @Size(max = 180) String name,
        @Size(max = 220) String slogan,
        @Size(max = 500) String logoPath,
        @Size(max = 4000) String address,
        @Size(max = 40) String phone,
        @Email @Size(max = 180) String email,
        @Size(max = 180) String academyName,
        @Size(max = 180) String capName,
        @NotBlank @Size(max = 100) String country,
        Map<String, Object> additionalInformation
) {}
