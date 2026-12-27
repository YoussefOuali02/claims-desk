package dev.claimsdesk.claims;

import dev.claimsdesk.claims.auth.Role;
import dev.claimsdesk.claims.auth.UserAccount;
import dev.claimsdesk.claims.auth.UserAccountRepository;
import dev.claimsdesk.claims.policy.Policy;
import dev.claimsdesk.claims.policy.PolicyRepository;
import java.time.LocalDate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Made-up users and policies, created once on an empty database. */
@Component
class DemoData implements ApplicationRunner {

    private final UserAccountRepository accounts;
    private final PolicyRepository policies;
    private final PasswordEncoder encoder;
    private final String demoPassword;

    DemoData(UserAccountRepository accounts, PolicyRepository policies, PasswordEncoder encoder,
            @Value("${app.demo-password}") String demoPassword) {
        this.accounts = accounts;
        this.policies = policies;
        this.encoder = encoder;
        this.demoPassword = demoPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (accounts.count() > 0) {
            return;
        }
        if (demoPassword.isBlank()) {
            throw new IllegalStateException("Set DEMO_PASSWORD: it is the password of the demo accounts");
        }
        UserAccount amira = account("amira", Role.CUSTOMER);
        UserAccount karim = account("karim", Role.CUSTOMER);
        account("hana", Role.HANDLER);

        LocalDate today = LocalDate.now();
        policies.save(new Policy("HOME-1001", amira.getId(), "12 Jasmine Street, Sample Town",
                today.minusYears(1), today.plusYears(1)));
        policies.save(new Policy("HOME-1002", karim.getId(), "8 Olive Avenue, Sample Town",
                today.minusYears(1), today.plusYears(1)));
    }

    private UserAccount account(String username, Role role) {
        return accounts.save(new UserAccount(username, encoder.encode(demoPassword), role));
    }
}
