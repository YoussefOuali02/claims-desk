package dev.claimsdesk.claims.claim;

import static org.assertj.core.api.Assertions.assertThat;

import dev.claimsdesk.claims.ApiClient;
import dev.claimsdesk.claims.ClaimTestSupport;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;

class DecisionIT extends ClaimTestSupport {

    private long claimInReview(ApiClient handler) {
        long id = newClaim(signedIn("amira"));
        assertThat(handler.post("/api/claims/" + id + "/start-review", Map.of()).status()).isEqualTo(200);
        return id;
    }

    private ApiClient.Reply decide(ApiClient client, long id, String outcome, String note) {
        return client.post("/api/claims/" + id + "/decision", Map.of("outcome", outcome, "note", note));
    }

    @Test
    void handlerApprovesAClaimInReview() {
        ApiClient hana = signedIn("hana");
        long id = claimInReview(hana);

        ApiClient.Reply reply = decide(hana, id, "APPROVED", "");

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.json().get("summary").get("status").asString()).isEqualTo("APPROVED");
        assertThat(reply.json().get("history").size()).isEqualTo(3);
        assertThat(reply.json().get("history").get(2).get("by").asString()).isEqualTo("hana");
    }

    @Test
    void customerCannotDecide() {
        long id = claimInReview(signedIn("hana"));
        ApiClient amira = signedIn("amira");

        assertThat(decide(amira, id, "APPROVED", "").status()).isEqualTo(403);
        assertThat(amira.post("/api/claims/" + id + "/start-review", Map.of()).status()).isEqualTo(403);
    }

    @Test
    void decidingSubmittedClaimIs409() {
        long id = newClaim(signedIn("amira"));

        assertThat(decide(signedIn("hana"), id, "APPROVED", "").status()).isEqualTo(409);
    }

    @Test
    void rejectWithoutNoteIs400() {
        assertNoteRequired("REJECTED");
    }

    @Test
    void needsInfoWithoutNoteIs400() {
        assertNoteRequired("NEEDS_INFO");
    }

    private void assertNoteRequired(String outcome) {
        ApiClient hana = signedIn("hana");
        long id = claimInReview(hana);

        ApiClient.Reply reply = decide(hana, id, outcome, "   ");

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.json().get("field").asString()).isEqualTo("note");
    }

    @Test
    void startReviewCannotSkipTheCustomersAnswer() {
        ApiClient hana = signedIn("hana");
        long id = claimInReview(hana);
        assertThat(decide(hana, id, "NEEDS_INFO", "Please send the plumber's quote.").status()).isEqualTo(200);

        assertThat(hana.post("/api/claims/" + id + "/start-review", Map.of()).status()).isEqualTo(409);
    }

    @Test
    void concurrentDecisionsGiveOneSuccess() {
        ApiClient first = signedIn("hana");
        ApiClient second = signedIn("hana");

        // Several rounds, because a single pair of requests may not happen to overlap.
        for (int round = 0; round < 5; round++) {
            long id = claimInReview(first);
            CountDownLatch go = new CountDownLatch(1);
            var approve = CompletableFuture.supplyAsync(() -> after(go, () -> decide(first, id, "APPROVED", "")));
            var reject = CompletableFuture.supplyAsync(
                    () -> after(go, () -> decide(second, id, "REJECTED", "Not covered")));
            go.countDown();

            assertThat(new int[] {approve.join().status(), reject.join().status()})
                    .containsExactlyInAnyOrder(200, 409);
            assertThat(first.get("/api/claims/" + id).json().get("history").size()).isEqualTo(3);
        }
    }

    private static <T> T after(CountDownLatch latch, java.util.function.Supplier<T> action) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        return action.get();
    }
}
