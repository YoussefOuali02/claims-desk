package dev.claimsdesk.claims.policy;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What the browser sees. The excess and limit are left out of the copy a claim keeps. */
public record PolicyView(String number, String address, LocalDate startDate, LocalDate endDate, BigDecimal excess,
        BigDecimal coverLimit) {
}
