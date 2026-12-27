package dev.claimsdesk.claims.claim;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

final class IncidentDates {

    // The date comes from the customer's calendar, which can be ahead of the server's.
    private static final ZoneOffset FURTHEST_AHEAD = ZoneOffset.ofHours(14);

    static boolean isFuture(LocalDate date, Clock clock) {
        return date.isAfter(LocalDate.now(clock.withZone(FURTHEST_AHEAD)));
    }
}
