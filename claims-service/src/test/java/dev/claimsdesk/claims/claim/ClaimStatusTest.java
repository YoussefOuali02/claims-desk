package dev.claimsdesk.claims.claim;

import static dev.claimsdesk.claims.claim.ClaimStatus.APPROVED;
import static dev.claimsdesk.claims.claim.ClaimStatus.IN_REVIEW;
import static dev.claimsdesk.claims.claim.ClaimStatus.NEEDS_INFO;
import static dev.claimsdesk.claims.claim.ClaimStatus.PAID;
import static dev.claimsdesk.claims.claim.ClaimStatus.REJECTED;
import static dev.claimsdesk.claims.claim.ClaimStatus.SUBMITTED;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClaimStatusTest {

    @Test
    void allowsExactlyTheseMoves() {
        List<String> allowed = new ArrayList<>();
        for (ClaimStatus from : ClaimStatus.values()) {
            for (ClaimStatus to : ClaimStatus.values()) {
                if (from.canMoveTo(to)) {
                    allowed.add(from + ">" + to);
                }
            }
        }

        assertThat(allowed).containsExactlyInAnyOrder(
                SUBMITTED + ">" + IN_REVIEW,
                IN_REVIEW + ">" + APPROVED,
                IN_REVIEW + ">" + REJECTED,
                IN_REVIEW + ">" + NEEDS_INFO,
                NEEDS_INFO + ">" + IN_REVIEW,
                APPROVED + ">" + PAID);
    }
}
