package dev.claimsdesk.claims.reading;

import static org.assertj.core.api.Assertions.assertThat;

import dev.claimsdesk.claims.ClaimTestSupport;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;

/** The address the AI service downloads files from. It has no session, only a shared token. */
class InternalFileIT extends ClaimTestSupport {

    private HttpResponse<byte[]> download(long claimId, long fileId, String authorization)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(
                "http://127.0.0.1:" + port + "/internal/claims/" + claimId + "/files/" + fileId));
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        try (HttpClient http = HttpClient.newHttpClient()) {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
        }
    }

    private long firstFileId(long claimId) {
        return jdbc.queryForObject("select min(id) from claims.claim_file where claim_id = ?", Long.class, claimId);
    }

    @Test
    void withTheTokenTheBytesAreServed() throws Exception {
        long claimId = newClaim(signedIn("amira"));

        HttpResponse<byte[]> reply = download(claimId, firstFileId(claimId), "Bearer " + SERVICE_TOKEN);

        assertThat(reply.statusCode()).isEqualTo(200);
        assertThat(reply.body()).isEqualTo(JPEG);
        assertThat(reply.headers().firstValue("Content-Type")).hasValue("image/jpeg");
    }

    @Test
    void withoutTheRightTokenNothingIsServed() throws Exception {
        long claimId = newClaim(signedIn("amira"));
        long fileId = firstFileId(claimId);

        assertThat(download(claimId, fileId, null).statusCode()).isEqualTo(401);
        assertThat(download(claimId, fileId, "Bearer wrong").statusCode()).isEqualTo(401);
        assertThat(download(claimId, fileId, SERVICE_TOKEN).statusCode()).isEqualTo(401);
        assertThat(download(999999, fileId, null).statusCode()).isEqualTo(401);
    }

    @Test
    void aFileOfAnotherClaimIsNotFound() throws Exception {
        long mine = newClaim(signedIn("amira"));
        long other = newClaim(signedIn("karim"));

        assertThat(download(mine, firstFileId(other), "Bearer " + SERVICE_TOKEN).statusCode()).isEqualTo(404);
    }

    @Test
    void aSignedInHandlerStillNeedsTheToken() {
        long claimId = newClaim(signedIn("amira"));

        assertThat(signedIn("hana").get("/internal/claims/" + claimId + "/files/" + firstFileId(claimId)).status())
                .isEqualTo(401);
    }
}
