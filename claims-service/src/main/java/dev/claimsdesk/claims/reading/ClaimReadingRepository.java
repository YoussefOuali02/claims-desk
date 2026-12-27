package dev.claimsdesk.claims.reading;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ClaimReadingRepository extends JpaRepository<ClaimReading, UUID> {

    Optional<ClaimReading> findFirstByClaimIdOrderByReadingDesc(Long claimId);
}
