package dev.claimsdesk.claims.reading;

import dev.claimsdesk.claims.claim.Claim;
import dev.claimsdesk.claims.claim.ClaimFileRepository;
import dev.claimsdesk.claims.claim.ClaimHistoryRepository;
import dev.claimsdesk.claims.claim.ClaimStatus;
import dev.claimsdesk.claims.messaging.OutboxMessage;
import dev.claimsdesk.claims.messaging.OutboxRepository;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Asks for a claim to be read. Nothing is sent here: the message goes to the outbox. */
@Service
public class ReadingRequests {

    private final ClaimReadingRepository readings;
    private final OutboxRepository outbox;
    private final ClaimFileRepository files;
    private final ClaimHistoryRepository histories;
    private final JsonMapper json;

    ReadingRequests(ClaimReadingRepository readings, OutboxRepository outbox, ClaimFileRepository files,
            ClaimHistoryRepository histories, JsonMapper json) {
        this.readings = readings;
        this.outbox = outbox;
        this.files = files;
        this.histories = histories;
        this.json = json;
    }

    /** Must join the caller's transaction, so the request exists exactly when the change to the claim does. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void request(Claim claim) {
        readings.lockClaim(claim.getId());
        int number = readings.findFirstByClaimIdOrderByReadingDesc(claim.getId())
                .map(latest -> latest.getReading() + 1)
                .orElse(1);
        UUID requestId = UUID.randomUUID();
        ReadingRequest request = new ReadingRequest(requestId, claim.getId(), number, claim.getIncidentDate(),
                LocalDate.ofInstant(claim.getCreatedAt(), ZoneOffset.UTC), claim.getClaimedAmount(),
                claim.getDescription(),
                histories.findByClaimIdOrderById(claim.getId()).stream()
                        .filter(entry -> entry.getNote() != null)
                        .map(entry -> new ReadingRequest.Message(
                                entry.getStatus() == ClaimStatus.IN_REVIEW ? "customer" : "handler",
                                entry.getNote()))
                        .toList(),
                files.findByClaimIdOrderById(claim.getId()).stream()
                        .map(file -> new ReadingRequest.FileRef(file.getId(), file.getName(), file.getContentType()))
                        .toList());
        readings.save(new ClaimReading(requestId, claim.getId(), number));
        outbox.save(new OutboxMessage(Topics.REQUESTED, String.valueOf(claim.getId()),
                json.writeValueAsString(request)));
    }
}
