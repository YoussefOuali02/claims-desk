package dev.claimsdesk.claims.policy;

import java.time.LocalDate;

public record PolicyView(Long id, String number, String address, LocalDate startDate, LocalDate endDate) {

    public static PolicyView of(Policy policy) {
        return new PolicyView(policy.getId(), policy.getNumber(), policy.getAddress(),
                policy.getStartDate(), policy.getEndDate());
    }
}
