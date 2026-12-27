package dev.claimsdesk.claims.policy;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.claimsdesk.claims.auth.AppUser;
import dev.claimsdesk.claims.auth.CurrentUser;

@RestController
class PolicyController {

    private final PolicyClient policies;

    PolicyController(PolicyClient policies) {
        this.policies = policies;
    }

    @GetMapping("/api/policies")
    List<PolicyView> own(@CurrentUser AppUser user) {
        return policies.ofHolder(user.username());
    }
}
