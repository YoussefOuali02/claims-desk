package dev.claimsdesk.claims.auth;

import java.io.Serializable;

/** The signed-in user, as the rest of the service sees them. Carries no password. */
public record AppUser(Long id, String username, Role role) implements Serializable {
}
