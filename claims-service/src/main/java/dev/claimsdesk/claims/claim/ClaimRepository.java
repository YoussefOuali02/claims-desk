package dev.claimsdesk.claims.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimRepository extends JpaRepository<Claim, Long> {
    List<Claim> findByOwnerIdOrderById(Long ownerId);

    List<Claim> findAllByOrderById();
}
