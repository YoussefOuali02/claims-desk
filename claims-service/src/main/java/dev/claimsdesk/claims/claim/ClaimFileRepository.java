package dev.claimsdesk.claims.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimFileRepository extends JpaRepository<ClaimFile, Long> {
    List<ClaimFile> findByClaimIdOrderById(Long claimId);
}
