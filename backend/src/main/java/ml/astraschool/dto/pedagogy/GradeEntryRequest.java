package ml.astraschool.dto.pedagogy;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record GradeEntryRequest(
        @NotNull @DecimalMin(value = "0.00") BigDecimal score,
        @Size(max = 2000) String comment
) {}
