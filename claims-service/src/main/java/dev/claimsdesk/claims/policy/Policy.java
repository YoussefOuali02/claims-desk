package dev.claimsdesk.claims.policy;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A policy as the policy service holds it. The claims service keeps none of its own. */
public record Policy(String number, String holder, String address, LocalDate startDate, LocalDate endDate,
        BigDecimal excess, BigDecimal coverLimit) {

    public boolean covers(LocalDate date) {
        return !date.isBefore(startDate) && !date.isAfter(endDate);
    }

    PolicyView view() {
        return new PolicyView(number, address, startDate, endDate, excess, coverLimit);
    }
}
