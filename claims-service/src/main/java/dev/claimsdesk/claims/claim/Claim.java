package dev.claimsdesk.claims.claim;

import dev.claimsdesk.claims.policy.Policy;
import dev.claimsdesk.claims.payout.PayoutView;
import dev.claimsdesk.claims.policy.PolicyView;
import dev.claimsdesk.claims.web.ApiException;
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
import org.springframework.http.HttpStatus;

@Entity
public class Claim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String policyNumber;
    private String policyAddress;
    private LocalDate policyStart;
    private LocalDate policyEnd;
    private Long ownerId;
    private LocalDate incidentDate;
    private String description;
    private BigDecimal claimedAmount;
    private BigDecimal approvedAmount;
    private BigDecimal excessApplied;
    private BigDecimal limitApplied;
    private BigDecimal paidAmount;
    @Enumerated(EnumType.STRING)
    private ClaimStatus status;
    private Instant createdAt;
    @Version
    private long version;

    protected Claim() {
    }

    Claim(Policy policy, Long ownerId, LocalDate incidentDate, String description, BigDecimal claimedAmount) {
        this.policyNumber = policy.number();
        this.policyAddress = policy.address();
        this.policyStart = policy.startDate();
        this.policyEnd = policy.endDate();
        this.ownerId = ownerId;
        this.incidentDate = incidentDate;
        this.description = description;
        this.claimedAmount = claimedAmount;
        this.status = ClaimStatus.SUBMITTED;
        this.createdAt = Instant.now();
    }

    /** The only way the status changes, so no path can skip the rules in {@link ClaimStatus}. */
    void moveTo(ClaimStatus next) {
        if (!status.canMoveTo(next)) {
            throw new ApiException(HttpStatus.CONFLICT, "A claim that is " + status + " cannot become " + next, null);
        }
        status = next;
    }

    void approve(BigDecimal amount) {
        moveTo(ClaimStatus.APPROVED);
        approvedAmount = amount;
    }

    public void paid(BigDecimal excess, BigDecimal coverLimit, BigDecimal amount) {
        moveTo(ClaimStatus.PAID);
        excessApplied = excess;
        limitApplied = coverLimit;
        paidAmount = amount;
    }

    /** Null until an amount is approved; its figures are null until the payout is recorded. */
    public PayoutView payout() {
        return approvedAmount == null ? null
                : new PayoutView(approvedAmount, excessApplied, limitApplied, paidAmount);
    }

    public String getPolicyNumber() {
        return policyNumber;
    }

    public BigDecimal getApprovedAmount() {
        return approvedAmount;
    }

    public String reference() {
        return "CD-%06d".formatted(id);
    }

    public Long getId() {
        return id;
    }

    /** The policy as it was when the claim was filed. */
    public PolicyView policy() {
        return new PolicyView(policyNumber, policyAddress, policyStart, policyEnd, null, null);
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
