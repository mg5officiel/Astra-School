package ml.astraschool.dto.students;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record StudentDepartureRequest(
        @NotNull DepartureType type,
        @NotBlank @Size(max = 1000) String reason,
        @Size(max = 180) String destinationSchool,
        LocalDate effectiveDate
) {
    public enum DepartureType {
        EXTERNAL_TRANSFER,
        WITHDRAWAL
    }
}
