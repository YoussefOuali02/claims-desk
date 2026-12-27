package dev.claimsdesk.claims.claim;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class IncidentDatesTest {

    // 00:30 on 11 January in Paris, while a server on UTC still says the 10th.
    private final Clock clock = Clock.fixed(Instant.parse("2027-01-10T23:30:00Z"), ZoneOffset.UTC);

    @Test
    void acceptsTodayAsTheCustomerSeesItAheadOfTheServer() {
        assertThat(IncidentDates.isFuture(LocalDate.parse("2027-01-11"), clock)).isFalse();
    }

    @Test
    void rejectsADateThatHasNotStartedAnywhere() {
        assertThat(IncidentDates.isFuture(LocalDate.parse("2027-01-12"), clock)).isTrue();
    }
}
