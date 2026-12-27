package dev.claimsdesk.claims.auth;

import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** What Spring Security keeps in the session. Controllers take {@code user} from it. */
public class AccountPrincipal implements UserDetails {

    private final AppUser user;
    private final String passwordHash;

    AccountPrincipal(UserAccount account) {
        this.user = new AppUser(account.getId(), account.getUsername(), account.getRole());
        this.passwordHash = account.getPasswordHash();
    }

    public AppUser getUser() {
        return user;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + user.role()));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return user.username();
    }
}
