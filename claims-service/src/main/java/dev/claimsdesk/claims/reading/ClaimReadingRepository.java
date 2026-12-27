package dev.claimsdesk.claims.reading;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface ClaimReadingRepository extends JpaRepository<ClaimReading, UUID> {

    Optional<ClaimReading> findFirstByClaimIdOrderByReadingDesc(Long claimId);

    /** Holds the claim's row until the transaction ends, so two requests cannot take the same number. */
    @Query(value = "select id from claims.claim where id = :claimId for no key update", nativeQuery = true)
    Optional<Long> lockClaim(Long claimId);
}
