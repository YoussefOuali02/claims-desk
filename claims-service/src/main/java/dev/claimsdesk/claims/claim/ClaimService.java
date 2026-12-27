package dev.claimsdesk.claims.claim;

import dev.claimsdesk.claims.auth.AppUser;
import dev.claimsdesk.claims.auth.Role;
import dev.claimsdesk.claims.file.FileStore;
import dev.claimsdesk.claims.file.StoredFile;
import dev.claimsdesk.claims.payout.Approvals;
import dev.claimsdesk.claims.policy.Policy;
import dev.claimsdesk.claims.reading.ReadingRequests;
import dev.claimsdesk.claims.web.ApiException;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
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
    private final FileStore store;
    private final ReadingRequests readings;
    private final Approvals approvals;

    ClaimService(ClaimRepository claims, ClaimHistoryRepository histories, ClaimFileRepository files,
            FileStore store, ReadingRequests readings, Approvals approvals) {
        this.claims = claims;
        this.histories = histories;
        this.files = files;
        this.store = store;
        this.readings = readings;
        this.approvals = approvals;
    }

    /** The policy is fetched by the caller, so that no transaction waits on the policy service. */
    public ClaimDetail file(AppUser user, NewClaim request, Policy policy, List<MultipartFile> uploads) {
        if (IncidentDates.isFuture(request.incidentDate(), Clock.systemUTC())) {
            throw ApiException.badRequest("incidentDate", "The incident date cannot be in the future");
        }
        if (!policy.covers(request.incidentDate())) {
            throw ApiException.badRequest("incidentDate", "The incident date is outside the policy period");
        }
        store.validate(uploads);

        Claim claim = claims.save(new Claim(policy, user.id(), request.incidentDate(),
                request.description(), request.claimedAmount()));
        attach(claim, uploads);
        histories.save(new ClaimHistory(claim, null, user.username()));
        readings.request(claim);
        return detail(claim);
    }

    @Transactional(readOnly = true)
    public List<ClaimSummary> list(AppUser user) {
        List<Claim> visible = user.role() == Role.HANDLER
                ? claims.findAllByOrderById()
                : claims.findByOwnerIdOrderById(user.id());
        return visible.stream().map(ClaimSummary::of).toList();
    }

    @Transactional(readOnly = true)
    public ClaimDetail get(AppUser user, Long id) {
        return detail(visibleTo(user, id));
    }

    public record Download(String name, String contentType, Resource content) {
    }

    @Transactional(readOnly = true)
    public Download download(AppUser user, Long claimId, Long fileId) {
        Claim claim = visibleTo(user, claimId);
        ClaimFile file = files.findByIdAndClaimId(fileId, claim.getId())
                .orElseThrow(() -> ApiException.notFound("No such file"));
        return new Download(file.getName(), file.getContentType(), store.load(file.getStorageKey()));
    }

    public ClaimDetail startReview(AppUser handler, Long id) {
        Claim claim = visibleTo(handler, id);
        // Narrower than the state rules: a claim waiting for information returns only when the customer answers.
        if (claim.getStatus() != ClaimStatus.SUBMITTED) {
            throw new ApiException(HttpStatus.CONFLICT, "Only a submitted claim can be taken into review", null);
        }
        return record(claim, ClaimStatus.IN_REVIEW, null, handler);
    }

    public ClaimDetail decide(AppUser handler, Long id, Decision decision) {
        Claim claim = visibleTo(handler, id);
        String note = decision.note() == null || decision.note().isBlank() ? null : decision.note().strip();
        if (note == null && decision.outcome() != Decision.Outcome.APPROVED) {
            throw ApiException.badRequest("note", "Explain the decision to the customer");
        }
        if (decision.outcome() != Decision.Outcome.APPROVED) {
            return record(claim, decision.outcome().status(), note, handler);
        }
        checkPayable(claim, decision.amount());
        claim.approve(decision.amount().setScale(2));
        ClaimDetail approved = write(claim, note, handler);
        approvals.publish(claim);
        return approved;
    }

    /** What the preview needs: the policy, once the amount is one that could be approved. */
    @Transactional(readOnly = true)
    public String policyToQuote(AppUser handler, Long id, BigDecimal amount) {
        Claim claim = visibleTo(handler, id);
        checkPayable(claim, amount);
        return claim.getPolicyNumber();
    }

    private static void checkPayable(Claim claim, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.compareTo(claim.getClaimedAmount()) > 0
                || amount.stripTrailingZeros().scale() > 2) {
            throw ApiException.badRequest("amount", "Enter an amount above zero and no more than was claimed");
        }
    }

    public ClaimDetail answer(AppUser owner, Long id, String message, List<MultipartFile> uploads) {
        Claim claim = visibleTo(owner, id);
        if (claim.getStatus() != ClaimStatus.NEEDS_INFO) {
            throw new ApiException(HttpStatus.CONFLICT, "This claim is not waiting for information", null);
        }
        // A form sends each line break as two characters; count it as the one that was typed.
        String typed = message.replace("\r\n", "\n");
        if (typed.isBlank() || typed.length() > 2000) {
            throw ApiException.badRequest("message", "Write a message of up to 2000 characters");
        }
        store.validate(uploads);
        attach(claim, uploads);
        ClaimDetail answered = record(claim, ClaimStatus.IN_REVIEW, typed.strip(), owner);
        readings.request(claim);
        return answered;
    }

    private ClaimDetail record(Claim claim, ClaimStatus next, String note, AppUser by) {
        claim.moveTo(next);
        return write(claim, note, by);
    }

    private ClaimDetail write(Claim claim, String note, AppUser by) {
        // Flush now: if another request changed the claim first, this fails before anything is answered.
        claims.flush();
        histories.save(new ClaimHistory(claim, note, by.username()));
        return detail(claim);
    }

    /** The one access rule: the handler sees every claim, a customer only their own. */
    private Claim visibleTo(AppUser user, Long id) {
        return claims.findById(id)
                .filter(claim -> user.role() == Role.HANDLER || claim.getOwnerId().equals(user.id()))
                .orElseThrow(() -> ApiException.notFound("No such claim"));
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
        return new ClaimDetail(ClaimSummary.of(claim), claim.policy(), claim.getDescription(),
                files.findByClaimIdOrderById(claim.getId()).stream()
                        .map(file -> new ClaimDetail.FileView(file.getId(), file.getName(),
                                file.getContentType(), file.getSize()))
                        .toList(),
                histories.findByClaimIdOrderById(claim.getId()).stream()
                        .map(entry -> new ClaimDetail.HistoryView(entry.getStatus(), entry.getNote(),
                                entry.getActor(), entry.getAt()))
                        .toList(),
                claim.payout());
    }
}
