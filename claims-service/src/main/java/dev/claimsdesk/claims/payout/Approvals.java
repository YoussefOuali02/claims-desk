package dev.claimsdesk.claims.payout;

import java.math.RoundingMode;
import java.time.Instant;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import dev.claimsdesk.claims.claim.Claim;
import dev.claimsdesk.claims.messaging.OutboxMessage;
import dev.claimsdesk.claims.messaging.OutboxRepository;
import tools.jackson.databind.json.JsonMapper;

/** Says that a claim was approved. The message goes to the outbox in the approval's own transaction. */
@Component
public class Approvals {

    private final OutboxRepository outbox;
    private final JsonMapper json;

    Approvals(OutboxRepository outbox, JsonMapper json) {
        this.outbox = outbox;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(Claim claim) {
        var message = new ClaimApproved(claim.getId(), claim.getPolicyNumber(),
                claim.getApprovedAmount().setScale(2, RoundingMode.UNNECESSARY), Instant.now());
        outbox.save(new OutboxMessage(PayoutTopics.APPROVED, String.valueOf(claim.getId()),
                json.writeValueAsString(message)));
    }
}
