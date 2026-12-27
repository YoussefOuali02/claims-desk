package dev.claimsdesk.claims.payout;

import java.math.BigDecimal;
import java.time.Instant;

record ClaimApproved(Long claimId, String policyNumber, BigDecimal approvedAmount, Instant approvedAt) {
}
