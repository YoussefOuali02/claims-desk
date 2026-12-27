package dev.claimsdesk.claims.claim;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record NewClaim(
        @NotNull @Pattern(regexp = "[A-Z0-9-]{1,20}", message = "Choose one of your policies") String policyNumber,
        @NotNull LocalDate incidentDate,
        @NotBlank @Size(min = 10, max = 2000) String description,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 10, fraction = 2)
        BigDecimal claimedAmount) {
}
