package dev.claimsdesk.claims.claim;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The amount matters only when the claim is approved. */
public record Decision(@NotNull Outcome outcome, @Size(max = 2000) String note, BigDecimal amount) {

    public enum Outcome {
        APPROVED(ClaimStatus.APPROVED),
        REJECTED(ClaimStatus.REJECTED),
        NEEDS_INFO(ClaimStatus.NEEDS_INFO);

        private final ClaimStatus status;

        Outcome(ClaimStatus status) {
            this.status = status;
        }

        ClaimStatus status() {
            return status;
        }
    }
}
