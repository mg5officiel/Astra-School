package ml.astraschool.dto.finance;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record FeeScheduleRequest(
        @NotNull UUID academicYearId,
        @NotBlank @Size(max = 30) String feeCode,
        UUID classLevelId,
        @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount,
        LocalDate dueDate,
        boolean mandatory
) {}
