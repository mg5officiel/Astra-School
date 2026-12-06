package ml.astraschool.dto.finance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PaymentCancellationRequest(
        @NotBlank @Size(max = 1000) String reason
) {}
