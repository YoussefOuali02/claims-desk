package dev.claimsdesk.claims.payout;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.claimsdesk.claims.claim.Claim;
import dev.claimsdesk.claims.claim.ClaimHistory;
import dev.claimsdesk.claims.claim.ClaimHistoryRepository;
import dev.claimsdesk.claims.claim.ClaimRepository;
import dev.claimsdesk.claims.claim.ClaimStatus;
import tools.jackson.databind.json.JsonMapper;

/** Marks a claim paid when the policy service says its payout is recorded. */
@Component
class PayoutListener {

    private static final Logger log = LoggerFactory.getLogger(PayoutListener.class);
    /** Who the history says paid it. */
    private static final String ACTOR = "payouts";

    private final ClaimRepository claims;
    private final ClaimHistoryRepository histories;
    private final JsonMapper json;

    PayoutListener(ClaimRepository claims, ClaimHistoryRepository histories, JsonMapper json) {
        this.claims = claims;
        this.histories = histories;
        this.json = json;
    }

    @KafkaListener(topics = PayoutTopics.RECORDED)
    @Transactional
    public void recorded(String payload) {
        PayoutRecorded message = json.readValue(payload, PayoutRecorded.class);
        if (message.claimId() == null || message.excess() == null || message.coverLimit() == null
                || message.amount() == null) {
            throw new IllegalArgumentException("A payout needs a claim and its figures");
        }
        Claim claim = claims.findById(message.claimId()).orElse(null);
        if (claim == null) {
            log.warn("A payout arrived for a claim this service does not have: {}", message.claimId());
        } else if (claim.getStatus() == ClaimStatus.APPROVED) {
            claim.paid(message.excess(), message.coverLimit(), message.amount());
            // No note: a claim's notes are what the customer and the handler said to each other.
            histories.save(new ClaimHistory(claim, null, ACTOR));
        } else if (claim.getStatus() != ClaimStatus.PAID) {
            log.warn("A payout arrived for claim {}, which is {}", message.claimId(), claim.getStatus());
        }
        // Already paid: the same message again.
    }
}
