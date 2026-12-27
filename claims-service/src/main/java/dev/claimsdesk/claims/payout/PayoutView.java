package dev.claimsdesk.claims.payout;

import java.math.BigDecimal;

/** What was approved and, once the policy service has recorded it, what is paid. */
public record PayoutView(BigDecimal approvedAmount, BigDecimal excess, BigDecimal coverLimit, BigDecimal amountPaid) {
}
