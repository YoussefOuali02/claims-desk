package dev.claimsdesk.claims.reading;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.claimsdesk.claims.ApiClient;
import dev.claimsdesk.claims.ClaimTestSupport;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.JsonNode;

/** Plays the AI service: publishes completed readings and checks what the handler then sees. */
class ReadingIT extends ClaimTestSupport {

    private static final String COMPLETED = "claim-reading.completed";

    @Autowired
    private KafkaTemplate<String, String> kafka;

    private JsonNode reading(ApiClient client, long claimId) {
        ApiClient.Reply reply = client.get("/api/claims/" + claimId + "/reading");
        assertThat(reply.status()).isEqualTo(200);
        return reply.json();
    }

    private UUID requestId(long claimId, int number) {
        return jdbc.queryForObject("select request_id from claims.claim_reading where claim_id = ? and reading = ?",
                UUID.class, claimId, number);
    }

    private String storedStatus(UUID requestId) {
        return jdbc.queryForObject("select status from claims.claim_reading where request_id = ?", String.class,
                requestId);
    }

    private void send(String payload) {
        kafka.send(COMPLETED, "key", payload).join();
    }

    private void complete(UUID requestId, long claimId, String status, String verdict) {
        send("""
                {"requestId":"%s","claimId":%d,"reading":1,"status":"%s","failure":null,
                 "result":{"verdict":"%s"}}""".formatted(requestId, claimId, status, verdict));
    }

    /** Waits until everything sent before this call has been handled, by sending one more and waiting for it. */
    private void settle(ApiClient amira) {
        long claimId = newClaim(amira);
        UUID sentinel = requestId(claimId, 1);
        complete(sentinel, claimId, "DONE", "APPROVE");
        await().atMost(Duration.ofSeconds(30)).until(() -> storedStatus(sentinel).equals("DONE"));
    }

    @Test
    void aNewClaimIsWaitingUntilTheResultArrives() {
        long claimId = newClaim(signedIn("amira"));
        ApiClient hana = signedIn("hana");
        assertThat(reading(hana, claimId).get("status").asString()).isEqualTo("WAITING");

        complete(requestId(claimId, 1), claimId, "DONE", "REJECT");

        await().atMost(Duration.ofSeconds(30))
                .until(() -> reading(hana, claimId).get("status").asString().equals("DONE"));
        assertThat(reading(hana, claimId).get("result").get("verdict").asString()).isEqualTo("REJECT");
    }

    @Test
    void aFailureIsShownWithItsReason() {
        long claimId = newClaim(signedIn("amira"));
        ApiClient hana = signedIn("hana");

        send("""
                {"requestId":"%s","claimId":%d,"reading":1,"status":"FAILED","failure":"The model refused.",
                 "result":null}""".formatted(requestId(claimId, 1), claimId));

        await().atMost(Duration.ofSeconds(30))
                .until(() -> reading(hana, claimId).get("status").asString().equals("FAILED"));
        assertThat(reading(hana, claimId).get("failure").asString()).isEqualTo("The model refused.");
    }

    @Test
    void aClaimFiledBeforeReadingsExistedHasNone() {
        long claimId = newClaim(signedIn("amira"));
        jdbc.update("delete from claims.claim_reading where claim_id = ?", claimId);

        assertThat(reading(signedIn("hana"), claimId).get("status").asString()).isEqualTo("NONE");
    }

    @Test
    void aCustomerNeverSeesAReading() {
        ApiClient amira = signedIn("amira");
        long claimId = newClaim(amira);

        assertThat(amira.get("/api/claims/" + claimId + "/reading").status()).isEqualTo(403);
        assertThat(amira.post("/api/claims/" + claimId + "/reading", Map.of()).status()).isEqualTo(403);
    }

    @Test
    void readingAnUnknownClaimIs404() {
        ApiClient hana = signedIn("hana");

        assertThat(hana.get("/api/claims/999999/reading").status()).isEqualTo(404);
        assertThat(hana.post("/api/claims/999999/reading", Map.of()).status()).isEqualTo(404);
    }

    @Test
    void theHandlerCanAskForTheClaimToBeReadAgain() {
        long claimId = newClaim(signedIn("amira"));
        ApiClient hana = signedIn("hana");

        assertThat(hana.post("/api/claims/" + claimId + "/reading", Map.of()).status()).isEqualTo(202);

        assertThat(reading(hana, claimId).get("status").asString()).isEqualTo("WAITING");
        assertThat(Topic.messages(KAFKA.getBootstrapServers(), "claim-reading.requested", claimId, 2))
                .extracting(message -> message.get("reading").asInt())
                .containsExactly(1, 2);
    }

    @Test
    void pressingSeveralTimesAtOnceNeverFails() {
        long claimId = newClaim(signedIn("amira"));
        List<ApiClient> handlers = IntStream.range(0, 5).mapToObj(i -> signedIn("hana")).toList();

        List<CompletableFuture<Integer>> presses = handlers.stream()
                .map(hana -> CompletableFuture.supplyAsync(
                        () -> hana.post("/api/claims/" + claimId + "/reading", Map.of()).status()))
                .toList();

        assertThat(presses).extracting(CompletableFuture::join).containsOnly(202);
    }

    @Test
    void aDecidedClaimCannotBeReadAgain() {
        long claimId = newClaim(signedIn("amira"));
        ApiClient hana = signedIn("hana");
        hana.post("/api/claims/" + claimId + "/start-review", Map.of());
        hana.post("/api/claims/" + claimId + "/decision", Map.of("outcome", "APPROVED", "amount", 600));

        assertThat(hana.post("/api/claims/" + claimId + "/reading", Map.of()).status()).isEqualTo(409);
    }

    @Test
    void aDuplicateResultChangesNothing() {
        ApiClient amira = signedIn("amira");
        long claimId = newClaim(amira);
        UUID first = requestId(claimId, 1);
        complete(first, claimId, "DONE", "APPROVE");

        complete(first, claimId, "DONE", "REJECT");
        settle(amira);

        assertThat(reading(signedIn("hana"), claimId).get("result").get("verdict").asString()).isEqualTo("APPROVE");
    }

    @Test
    void anOlderReadingArrivingLateDoesNotReplaceTheNewest() {
        ApiClient amira = signedIn("amira");
        long claimId = newClaim(amira);
        ApiClient hana = signedIn("hana");
        hana.post("/api/claims/" + claimId + "/reading", Map.of());

        complete(requestId(claimId, 2), claimId, "DONE", "REJECT");
        complete(requestId(claimId, 1), claimId, "DONE", "APPROVE");
        settle(amira);

        assertThat(reading(hana, claimId).get("result").get("verdict").asString()).isEqualTo("REJECT");
    }

    @Test
    void messagesThatMakeNoSenseAreSkipped() {
        send("this is not JSON");
        send("{}");
        complete(UUID.randomUUID(), 1, "DONE", "APPROVE");

        settle(signedIn("amira"));
    }
}
