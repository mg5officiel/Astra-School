package ml.astraschool.dto.finance;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record PaymentRequest(
        @NotNull UUID enrollmentId,
        @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
        @NotBlank @Pattern(regexp = "CASH|BANK_TRANSFER|MOBILE_MONEY|CHEQUE|OTHER") String paymentMethod,
        @Size(max = 120) String reference,
        @Size(max = 2000) String notes,
        @NotEmpty List<@Valid Allocation> allocations
) {
    public record Allocation(
            @NotNull UUID chargeId,
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount
    ) {}
}
