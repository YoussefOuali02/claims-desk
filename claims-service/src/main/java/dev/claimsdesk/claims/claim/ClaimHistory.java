package dev.claimsdesk.claims.claim;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;

/** One line of the audit trail. Rows are only ever added. */
@Entity
public class ClaimHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long claimId;
    @Enumerated(EnumType.STRING)
    private ClaimStatus status;
    private String note;
    private String actor;
    private Instant at;

    protected ClaimHistory() {
    }

    public ClaimHistory(Claim claim, String note, String actor) {
        this.claimId = claim.getId();
        this.status = claim.getStatus();
        this.note = note;
        this.actor = actor;
        this.at = Instant.now();
    }

    public ClaimStatus getStatus() {
        return status;
    }

    public String getNote() {
        return note;
    }

    public String getActor() {
        return actor;
    }

    public Instant getAt() {
        return at;
    }
}
