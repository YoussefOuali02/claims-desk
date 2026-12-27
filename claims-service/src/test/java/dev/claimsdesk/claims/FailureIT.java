package dev.claimsdesk.claims;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.io.IOException;

import dev.claimsdesk.claims.auth.UserAccountRepository;
import dev.claimsdesk.claims.claim.ClaimHistoryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** What the service does when the database lets it down. Its own context, closed afterwards. */
@DirtiesContext
@TestPropertySource(properties = "spring.kafka.listener.auto-startup=false")
class FailureIT extends ClaimTestSupport {

    @MockitoSpyBean
    private UserAccountRepository accounts;

    @MockitoSpyBean
    private ClaimHistoryRepository histories;

    @Test
    void anOutageAtSignInIsNotCalledAWrongPassword() {
        doThrow(new DataAccessResourceFailureException("the database is away"))
                .when(accounts).findByUsername("karim");

        ApiClient.Reply reply = anonymous().login("karim", PASSWORD);

        assertThat(reply.status()).isEqualTo(503);
        assertThat(reply.json().get("detail").asString())
                .isEqualTo("Sign-in is not available right now. Try again in a moment.");
    }

    @Test
    void theUploadsOfAClaimThatCouldNotBeSavedAreRemoved() throws IOException {
        ApiClient amira = signedIn("amira");
        var claim = claimFields(ownPolicy(amira));
        long claims = claimCount();
        long files = storedFileCount();
        // Fails after the photo is already on disk.
        doThrow(new DataAccessResourceFailureException("the database is away"))
                .when(histories).save(any());

        ApiClient.Reply reply = file(amira, claim, ApiClient.Part.file("leak.jpg", "image/jpeg", JPEG));

        assertThat(reply.status()).isEqualTo(500);
        assertThat(claimCount()).isEqualTo(claims);
        assertThat(storedFileCount()).isEqualTo(files);
    }
}
