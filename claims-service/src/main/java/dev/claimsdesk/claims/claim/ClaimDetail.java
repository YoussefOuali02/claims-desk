package dev.claimsdesk.claims.claim;

import dev.claimsdesk.claims.payout.PayoutView;
import dev.claimsdesk.claims.policy.PolicyView;
import java.time.Instant;
import java.util.List;

public record ClaimDetail(ClaimSummary summary, PolicyView policy, String description,
        List<FileView> files, List<HistoryView> history, PayoutView payout) {

    public record FileView(Long id, String name, String contentType, long size) {
    }

    public record HistoryView(ClaimStatus status, String note, String by, Instant at) {
    }
}
