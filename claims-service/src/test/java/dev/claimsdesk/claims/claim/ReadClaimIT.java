package dev.claimsdesk.claims.claim;

import static org.assertj.core.api.Assertions.assertThat;

import dev.claimsdesk.claims.ApiClient;
import dev.claimsdesk.claims.ClaimTestSupport;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReadClaimIT extends ClaimTestSupport {

    @Test
    void customerListsOnlyOwn() {
        ApiClient amira = signedIn("amira");
        ApiClient karim = signedIn("karim");
        long amirasClaim = newClaim(amira);
        long karimsClaim = newClaim(karim);

        assertThat(ids(amira.get("/api/claims"))).contains(amirasClaim).doesNotContain(karimsClaim);
    }

    @Test
    void handlerListsAllOldestFirst() {
        long first = newClaim(signedIn("amira"));
        long second = newClaim(signedIn("karim"));

        List<Long> listed = ids(signedIn("hana").get("/api/claims"));

        assertThat(listed).containsSubsequence(first, second);
    }

    @Test
    void ownerAndHandlerSeeTheDetail() {
        ApiClient amira = signedIn("amira");
        long id = newClaim(amira);

        assertThat(amira.get("/api/claims/" + id).status()).isEqualTo(200);
        ApiClient.Reply asHandler = signedIn("hana").get("/api/claims/" + id);
        assertThat(asHandler.status()).isEqualTo(200);
        assertThat(asHandler.json().get("policy").get("number").asString()).isEqualTo("HOME-1001");
    }

    @Test
    void otherCustomersClaimIs404() {
        long amirasClaim = newClaim(signedIn("amira"));

        assertThat(signedIn("karim").get("/api/claims/" + amirasClaim).status()).isEqualTo(404);
    }

    @Test
    void otherCustomersFileIs404() {
        ApiClient amira = signedIn("amira");
        long claim = newClaim(amira);
        long file = amira.get("/api/claims/" + claim).json().get("files").get(0).get("id").asLong();

        assertThat(signedIn("karim").get("/api/claims/" + claim + "/files/" + file).status()).isEqualTo(404);
    }

    @Test
    void fileOfAnotherClaimIs404() {
        ApiClient amira = signedIn("amira");
        ApiClient karim = signedIn("karim");
        long amirasClaim = newClaim(amira);
        long karimsClaim = newClaim(karim);
        long karimsFile = karim.get("/api/claims/" + karimsClaim).json().get("files").get(0).get("id").asLong();

        // Asking for someone else's file through your own claim must not work either.
        assertThat(amira.get("/api/claims/" + amirasClaim + "/files/" + karimsFile).status()).isEqualTo(404);
    }

    @Test
    void ownerDownloadsSameBytes() {
        ApiClient amira = signedIn("amira");
        long claim = newClaim(amira);
        long file = amira.get("/api/claims/" + claim).json().get("files").get(0).get("id").asLong();

        ApiClient.Reply download = amira.get("/api/claims/" + claim + "/files/" + file);

        assertThat(download.status()).isEqualTo(200);
        assertThat(download.bytes()).isEqualTo(JPEG);
        assertThat(download.headers().firstValue("content-type")).contains("image/jpeg");
        assertThat(download.headers().firstValue("content-disposition").orElse("")).startsWith("attachment");
        assertThat(download.headers().firstValue("x-content-type-options")).contains("nosniff");
    }

    private List<Long> ids(ApiClient.Reply reply) {
        assertThat(reply.status()).isEqualTo(200);
        List<Long> ids = new ArrayList<>();
        reply.json().forEach(claim -> ids.add(claim.get("id").asLong()));
        return ids;
    }
}
