package dev.claimsdesk.claims.auth;

import static org.assertj.core.api.Assertions.assertThat;

import dev.claimsdesk.claims.ApiClient;
import dev.claimsdesk.claims.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuthIT extends IntegrationTest {

    @Test
    void validLoginReturnsRole() {
        ApiClient client = anonymous();

        ApiClient.Reply login = client.login("hana", PASSWORD);

        assertThat(login.status()).isEqualTo(200);
        assertThat(login.json().get("role").asString()).isEqualTo("HANDLER");
        ApiClient.Reply me = client.get("/api/auth/me");
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.json().get("username").asString()).isEqualTo("hana");
    }

    @Test
    void wrongPasswordIs401() {
        assertThat(anonymous().login("hana", "not-the-password").status()).isEqualTo(401);
    }

    @Test
    void anonymousMeIs401() {
        assertThat(anonymous().get("/api/auth/me").status()).isEqualTo(401);
    }

    @Test
    void postWithoutCsrfIs403() {
        ApiClient.Reply reply = anonymous()
                .postWithoutCsrf("/api/auth/login", Map.of("username", "hana", "password", PASSWORD));

        assertThat(reply.status()).isEqualTo(403);
    }

    @Test
    void logoutEndsTheSession() {
        ApiClient client = signedIn("amira");

        assertThat(client.post("/api/auth/logout", Map.of()).status()).isEqualTo(204);
        assertThat(client.get("/api/auth/me").status()).isEqualTo(401);
    }
}
