package dev.claimsdesk.claims.policy;

import java.math.BigDecimal;

/** What an amount would pay, as the policy service works it out. */
public record PayoutQuote(BigDecimal approved, BigDecimal excess, BigDecimal coverLimit, BigDecimal payable) {
}
