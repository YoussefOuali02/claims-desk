package dev.claimsdesk.claims.claim;

public enum ClaimStatus {
    SUBMITTED,
    IN_REVIEW,
    NEEDS_INFO,
    APPROVED,
    REJECTED,
    PAID;

    public boolean canMoveTo(ClaimStatus next) {
        return switch (this) {
            case SUBMITTED -> next == IN_REVIEW;
            case IN_REVIEW -> next == APPROVED || next == REJECTED || next == NEEDS_INFO;
            case NEEDS_INFO -> next == IN_REVIEW;
            case APPROVED -> next == PAID;
            case REJECTED, PAID -> false;
        };
    }
}
