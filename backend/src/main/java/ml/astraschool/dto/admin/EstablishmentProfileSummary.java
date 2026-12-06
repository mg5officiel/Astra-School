package ml.astraschool.dto.admin;

import java.util.Map;

public record EstablishmentProfileSummary(
        String name,
        String slogan,
        String logoPath,
        String address,
        String phone,
        String email,
        String academyName,
        String capName,
        String country,
        Map<String, Object> additionalInformation
) {}
