package dev.claimsdesk.claims.reading;

import dev.claimsdesk.claims.claim.Claim;
import dev.claimsdesk.claims.claim.ClaimRepository;
import dev.claimsdesk.claims.claim.ClaimStatus;
import dev.claimsdesk.claims.web.ApiException;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
@Transactional
class ReadingService {

    private static final Set<ClaimStatus> DECIDED =
            EnumSet.of(ClaimStatus.APPROVED, ClaimStatus.REJECTED, ClaimStatus.PAID);

    private final ClaimRepository claims;
    private final ClaimReadingRepository readings;
    private final ReadingRequests requests;
    private final JsonMapper json;

    ReadingService(ClaimRepository claims, ClaimReadingRepository readings, ReadingRequests requests,
            JsonMapper json) {
        this.claims = claims;
        this.readings = readings;
        this.requests = requests;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public ReadingView newest(Long claimId) {
        find(claimId);
        return readings.findFirstByClaimIdOrderByReadingDesc(claimId)
                .map(reading -> new ReadingView(reading.getStatus().name(), reading.getRequestedAt(),
                        reading.getFailure(),
                        reading.getResult() == null ? null : json.readTree(reading.getResult())))
                .orElseGet(() -> new ReadingView("NONE", null, null, null));
    }

    public void readAgain(Long claimId) {
        // Lock before looking, so a decision made at the same moment is seen.
        readings.lockClaim(claimId);
        Claim claim = find(claimId);
        if (DECIDED.contains(claim.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "This claim is already decided", null);
        }
        requests.request(claim);
    }

    private Claim find(Long claimId) {
        return claims.findById(claimId).orElseThrow(() -> ApiException.notFound("No such claim"));
    }
}
