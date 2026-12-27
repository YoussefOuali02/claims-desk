package dev.claimsdesk.claims.policy;

import dev.claimsdesk.claims.auth.AppUser;
import dev.claimsdesk.claims.auth.CurrentUser;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PolicyController {

    private final PolicyRepository policies;

    PolicyController(PolicyRepository policies) {
        this.policies = policies;
    }

    @GetMapping("/api/policies")
    List<PolicyView> own(@CurrentUser AppUser user) {
        return policies.findByHolderIdOrderByNumber(user.id()).stream().map(PolicyView::of).toList();
    }
}
