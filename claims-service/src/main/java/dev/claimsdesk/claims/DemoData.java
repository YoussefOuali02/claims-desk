package dev.claimsdesk.claims;

import dev.claimsdesk.claims.auth.Role;
import dev.claimsdesk.claims.auth.UserAccount;
import dev.claimsdesk.claims.auth.UserAccountRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Made-up users, created once on an empty database. The policy service has their policies. */
@Component
class DemoData implements ApplicationRunner {

    private final UserAccountRepository accounts;
    private final PasswordEncoder encoder;
    private final String demoPassword;

    DemoData(UserAccountRepository accounts, PasswordEncoder encoder,
            @Value("${app.demo-password}") String demoPassword) {
        this.accounts = accounts;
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
        account("amira", Role.CUSTOMER);
        account("karim", Role.CUSTOMER);
        account("hana", Role.HANDLER);
    }

    private void account(String username, Role role) {
        accounts.save(new UserAccount(username, encoder.encode(demoPassword), role));
    }
}
