package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record SubjectCoefficientValueRequest(
        @NotNull @DecimalMin(value = "0.01") BigDecimal coefficient
) {}
