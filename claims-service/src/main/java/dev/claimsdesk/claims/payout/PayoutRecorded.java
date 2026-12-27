package dev.claimsdesk.claims.payout;

import java.math.BigDecimal;
import java.time.Instant;

record PayoutRecorded(Long claimId, BigDecimal approvedAmount, BigDecimal excess, BigDecimal coverLimit,
        BigDecimal amount, Instant recordedAt) {
}
