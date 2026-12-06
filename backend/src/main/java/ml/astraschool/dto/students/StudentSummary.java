package ml.astraschool.dto.students;

import java.time.LocalDate;
import java.util.UUID;

public record StudentSummary(
        UUID id, String studentNumber, String firstName, String lastName,
        LocalDate dateOfBirth, String placeOfBirth, String gender,
        String nationality, String address, String phone, String email, String status
) {}
