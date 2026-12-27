package dev.claimsdesk.claims.reading;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;

/** One time the AI service was asked to read a claim, and what came back. */
@Entity
class ClaimReading {

    enum Status {
        WAITING, DONE, FAILED, OFF
    }

    @Id
    private UUID requestId;
    private Long claimId;
    private int reading;
    @Enumerated(EnumType.STRING)
    private Status status;
    private String failure;
    private String result;
    private Instant requestedAt;
    private Instant completedAt;

    protected ClaimReading() {
    }

    ClaimReading(UUID requestId, Long claimId, int reading) {
        this.requestId = requestId;
        this.claimId = claimId;
        this.reading = reading;
        this.status = Status.WAITING;
        this.requestedAt = Instant.now();
    }

    /** Takes the first answer only: the same message can arrive twice. */
    void complete(Status outcome, String reason, String resultJson) {
        if (status != Status.WAITING) {
            return;
        }
        status = outcome;
        failure = reason;
        result = resultJson;
        completedAt = Instant.now();
    }

    int getReading() {
        return reading;
    }

    Status getStatus() {
        return status;
    }

    String getFailure() {
        return failure;
    }

    String getResult() {
        return result;
    }

    Instant getRequestedAt() {
        return requestedAt;
    }
}
