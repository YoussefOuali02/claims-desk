package dev.claimsdesk.claims.claim;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimFileRepository extends JpaRepository<ClaimFile, Long> {
    List<ClaimFile> findByClaimIdOrderById(Long claimId);

    Optional<ClaimFile> findByIdAndClaimId(Long id, Long claimId);
}
