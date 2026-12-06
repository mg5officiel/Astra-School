package ml.astraschool.dto.students;

import java.util.UUID;

public record GuardianSummary(
        UUID id, String firstName, String lastName, String relationship,
        String phone, String email, String address, String profession,
        boolean primary, boolean receivesNotifications
) {}
