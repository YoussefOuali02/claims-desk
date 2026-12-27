package dev.claimsdesk.claims.claim;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record ClaimSummary(Long id, String reference, ClaimStatus status, LocalDate incidentDate,
        BigDecimal claimedAmount, Instant createdAt) {

    static ClaimSummary of(Claim claim) {
        return new ClaimSummary(claim.getId(), claim.reference(), claim.getStatus(), claim.getIncidentDate(),
                claim.getClaimedAmount(), claim.getCreatedAt());
    }
}
