package dev.claimsdesk.claims.claim;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record Decision(@NotNull Outcome outcome, @Size(max = 2000) String note) {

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
