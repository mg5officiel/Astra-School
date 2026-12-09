package ml.astraschool.dto.admin;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record UserSummary(
        UUID id, String username, String firstName, String lastName,
        String email, String phone, boolean enabled, boolean mustChangePassword,
        List<String> roles, OffsetDateTime createdAt
) {}
