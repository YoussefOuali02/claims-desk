package dev.claimsdesk.claims.claim;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
public class Claim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long policyId;
    private Long ownerId;
    private LocalDate incidentDate;
    private String description;
    private BigDecimal claimedAmount;
    @Enumerated(EnumType.STRING)
    private ClaimStatus status;
    private Instant createdAt;
    @Version
    private long version;

    protected Claim() {
    }

    Claim(Long policyId, Long ownerId, LocalDate incidentDate, String description, BigDecimal claimedAmount) {
        this.policyId = policyId;
        this.ownerId = ownerId;
        this.incidentDate = incidentDate;
        this.description = description;
        this.claimedAmount = claimedAmount;
        this.status = ClaimStatus.SUBMITTED;
        this.createdAt = Instant.now();
    }

    public String reference() {
        return "CD-%06d".formatted(id);
    }

    public Long getId() {
        return id;
    }

    public Long getPolicyId() {
        return policyId;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public LocalDate getIncidentDate() {
        return incidentDate;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getClaimedAmount() {
        return claimedAmount;
    }

    public ClaimStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
