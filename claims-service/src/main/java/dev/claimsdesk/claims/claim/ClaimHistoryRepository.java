package dev.claimsdesk.claims.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimHistoryRepository extends JpaRepository<ClaimHistory, Long> {
    List<ClaimHistory> findByClaimIdOrderById(Long claimId);
}
