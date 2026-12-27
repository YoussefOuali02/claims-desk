package dev.claimsdesk.claims.claim;

import static org.assertj.core.api.Assertions.assertThat;

import dev.claimsdesk.claims.ApiClient;
import dev.claimsdesk.claims.ClaimTestSupport;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FileClaimIT extends ClaimTestSupport {

    @Test
    void customerSeesOwnPolicies() {
        ApiClient.Reply reply = signedIn("amira").get("/api/policies");

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.json().size()).isEqualTo(1);
        assertThat(reply.json().get(0).get("number").asString()).isEqualTo("HOME-1001");
    }

    @Test
    void filingCreatesSubmittedClaimWithHistory() {
        ApiClient amira = signedIn("amira");

        ApiClient.Reply reply = file(amira, claimFields(ownPolicyId(amira)),
                ApiClient.Part.file("leak.jpg", "image/jpeg", JPEG),
                ApiClient.Part.file("quote.pdf", "application/pdf", PDF));

        assertThat(reply.status()).isEqualTo(201);
        var claim = reply.json();
        assertThat(claim.get("summary").get("status").asString()).isEqualTo("SUBMITTED");
        assertThat(claim.get("summary").get("reference").asString()).matches("CD-\\d{6}");
        assertThat(claim.get("files").size()).isEqualTo(2);
        assertThat(claim.get("history").size()).isEqualTo(1);
        assertThat(claim.get("history").get(0).get("by").asString()).isEqualTo("amira");
    }

    @Test
    void futureIncidentDateIs400() {
        assertRejectedField("incidentDate", LocalDate.now().plusDays(2).toString(), "incidentDate");
    }

    @Test
    void dateOutsidePolicyIs400() {
        assertRejectedField("incidentDate", LocalDate.now().minusYears(2).toString(), "incidentDate");
    }

    @Test
    void shortDescriptionIs400() {
        assertRejectedField("description", "too short", "description");
    }

    @Test
    void zeroAmountIs400() {
        assertRejectedField("claimedAmount", 0, "claimedAmount");
    }

    private void assertRejectedField(String name, Object value, String expectedField) {
        ApiClient amira = signedIn("amira");
        Map<String, Object> claim = claimFields(ownPolicyId(amira));
        claim.put(name, value);

        ApiClient.Reply reply = file(amira, claim);

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.json().get("field").asString()).isEqualTo(expectedField);
    }

    @Test
    void otherCustomersPolicyIs404() {
        long karimsPolicy = ownPolicyId(signedIn("karim"));

        ApiClient.Reply reply = file(signedIn("amira"), claimFields(karimsPolicy));

        assertThat(reply.status()).isEqualTo(404);
    }

    @Test
    void handlerCannotFile() {
        long policy = ownPolicyId(signedIn("amira"));

        assertThat(file(signedIn("hana"), claimFields(policy)).status()).isEqualTo(403);
    }

    @Test
    void disguisedFileIs415() {
        ApiClient amira = signedIn("amira");

        ApiClient.Reply reply = file(amira, claimFields(ownPolicyId(amira)),
                ApiClient.Part.file("photo.jpg", "image/jpeg", "<html>not a photo</html>".getBytes()));

        assertThat(reply.status()).isEqualTo(415);
        assertThat(reply.json().get("field").asString()).isEqualTo("files");
    }

    @Test
    void file11MbIs413() {
        ApiClient amira = signedIn("amira");
        byte[] huge = new byte[11 * 1024 * 1024];
        System.arraycopy(JPEG, 0, huge, 0, JPEG.length);

        ApiClient.Reply reply = file(amira, claimFields(ownPolicyId(amira)),
                ApiClient.Part.file("huge.jpg", "image/jpeg", huge));

        assertThat(reply.status()).isEqualTo(413);
        assertThat(reply.json().get("detail").asString()).isEqualTo("Attach at most 5 files of up to 10 MB each");
    }

    @Test
    void sixFilesIs400() {
        ApiClient amira = signedIn("amira");
        ApiClient.Part photo = ApiClient.Part.file("leak.jpg", "image/jpeg", JPEG);

        ApiClient.Reply reply = file(amira, claimFields(ownPolicyId(amira)),
                photo, photo, photo, photo, photo, photo);

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.json().get("field").asString()).isEqualTo("files");
    }

    @Test
    void oneBadFileSavesNothing() throws IOException {
        ApiClient amira = signedIn("amira");
        long claimsBefore = claimCount();
        long filesBefore = storedFileCount();

        ApiClient.Reply reply = file(amira, claimFields(ownPolicyId(amira)),
                ApiClient.Part.file("leak.jpg", "image/jpeg", JPEG),
                ApiClient.Part.file("virus.pdf", "application/pdf", "MZ executable".getBytes()));

        assertThat(reply.status()).isEqualTo(415);
        assertThat(claimCount()).isEqualTo(claimsBefore);
        assertThat(storedFileCount()).isEqualTo(filesBefore);
    }
}
