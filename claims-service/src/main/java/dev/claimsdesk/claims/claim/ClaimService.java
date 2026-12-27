package dev.claimsdesk.claims.claim;

import dev.claimsdesk.claims.auth.AppUser;
import dev.claimsdesk.claims.file.FileStore;
import dev.claimsdesk.claims.file.StoredFile;
import dev.claimsdesk.claims.policy.Policy;
import dev.claimsdesk.claims.policy.PolicyRepository;
import dev.claimsdesk.claims.policy.PolicyView;
import dev.claimsdesk.claims.web.ApiException;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
public class ClaimService {

    private final ClaimRepository claims;
    private final ClaimHistoryRepository histories;
    private final ClaimFileRepository files;
    private final PolicyRepository policies;
    private final FileStore store;

    ClaimService(ClaimRepository claims, ClaimHistoryRepository histories, ClaimFileRepository files,
            PolicyRepository policies, FileStore store) {
        this.claims = claims;
        this.histories = histories;
        this.files = files;
        this.policies = policies;
        this.store = store;
    }

    public ClaimDetail file(AppUser user, NewClaim request, List<MultipartFile> uploads) {
        // Someone else's policy looks exactly like a missing one.
        Policy policy = policies.findById(request.policyId())
                .filter(candidate -> candidate.getHolderId().equals(user.id()))
                .orElseThrow(() -> ApiException.notFound("No such policy"));
        if (request.incidentDate().isAfter(LocalDate.now())) {
            throw ApiException.badRequest("incidentDate", "The incident date cannot be in the future");
        }
        if (!policy.covers(request.incidentDate())) {
            throw ApiException.badRequest("incidentDate", "The incident date is outside the policy period");
        }
        store.validate(uploads);

        Claim claim = claims.save(new Claim(policy.getId(), user.id(), request.incidentDate(),
                request.description(), request.claimedAmount()));
        attach(claim, uploads);
        histories.save(new ClaimHistory(claim, null, user.username()));
        return detail(claim);
    }

    /** Stores the uploads, and removes them again if the surrounding transaction does not commit. */
    private void attach(Claim claim, List<MultipartFile> uploads) {
        for (MultipartFile upload : uploads) {
            StoredFile stored = store.save(upload);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        store.delete(stored.key());
                    }
                }
            });
            files.save(new ClaimFile(claim.getId(), stored));
        }
    }

    private ClaimDetail detail(Claim claim) {
        PolicyView policy = PolicyView.of(policies.findById(claim.getPolicyId()).orElseThrow());
        return new ClaimDetail(ClaimSummary.of(claim), policy, claim.getDescription(),
                files.findByClaimIdOrderById(claim.getId()).stream()
                        .map(file -> new ClaimDetail.FileView(file.getId(), file.getName(),
                                file.getContentType(), file.getSize()))
                        .toList(),
                histories.findByClaimIdOrderById(claim.getId()).stream()
                        .map(entry -> new ClaimDetail.HistoryView(entry.getStatus(), entry.getNote(),
                                entry.getActor(), entry.getAt()))
                        .toList());
    }
}
