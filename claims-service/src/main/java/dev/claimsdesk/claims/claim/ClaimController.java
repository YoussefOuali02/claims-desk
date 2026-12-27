package dev.claimsdesk.claims.claim;

import dev.claimsdesk.claims.auth.AppUser;
import dev.claimsdesk.claims.auth.CurrentUser;
import dev.claimsdesk.claims.policy.Policy;
import dev.claimsdesk.claims.policy.PayoutQuote;
import dev.claimsdesk.claims.policy.PolicyClient;
import dev.claimsdesk.claims.web.ApiException;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/claims")
class ClaimController {

    private final ClaimService claims;
    private final PolicyClient policies;

    ClaimController(ClaimService claims, PolicyClient policies) {
        this.claims = claims;
        this.policies = policies;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ClaimDetail file(@CurrentUser AppUser user,
            @Valid @RequestPart("claim") NewClaim claim,
            @RequestPart(name = "files", required = false) List<MultipartFile> files) {
        // Someone else's policy looks exactly like a missing one.
        Policy policy = policies.find(claim.policyNumber())
                .filter(candidate -> candidate.holder().equals(user.username()))
                .orElseThrow(() -> ApiException.notFound("No such policy"));
        return claims.file(user, claim, policy, files == null ? List.of() : files);
    }

    @GetMapping
    List<ClaimSummary> list(@CurrentUser AppUser user) {
        return claims.list(user);
    }

    @GetMapping("/{id}")
    ClaimDetail get(@CurrentUser AppUser user, @PathVariable Long id) {
        return claims.get(user, id);
    }

    @PostMapping("/{id}/start-review")
    ClaimDetail startReview(@CurrentUser AppUser user, @PathVariable Long id) {
        return claims.startReview(user, id);
    }

    @PostMapping("/{id}/decision")
    ClaimDetail decide(@CurrentUser AppUser user, @PathVariable Long id, @Valid @RequestBody Decision decision) {
        return claims.decide(user, id, decision);
    }

    /** What approving this amount would pay. Nothing is recorded. */
    @GetMapping("/{id}/payout-quote")
    PayoutQuote quote(@CurrentUser AppUser user, @PathVariable Long id, @RequestParam BigDecimal amount) {
        return policies.quote(claims.policyToQuote(user, id, amount), amount);
    }

    @PostMapping(path = "/{id}/answer", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ClaimDetail answer(@CurrentUser AppUser user, @PathVariable Long id,
            @RequestParam(name = "message", defaultValue = "") String message,
            @RequestPart(name = "files", required = false) List<MultipartFile> files) {
        return claims.answer(user, id, message, files == null ? List.of() : files);
    }

    /** Always sent as a download, so an uploaded file is never rendered on the application's origin. */
    @GetMapping("/{id}/files/{fileId}")
    ResponseEntity<Resource> download(@CurrentUser AppUser user, @PathVariable Long id, @PathVariable Long fileId) {
        ClaimService.Download file = claims.download(user, id, fileId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.name(), StandardCharsets.UTF_8).build().toString())
                .body(file.content());
    }
}
