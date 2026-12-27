package dev.claimsdesk.claims.payout;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import dev.claimsdesk.claims.ApiClient;
import dev.claimsdesk.claims.ClaimTestSupport;
import dev.claimsdesk.claims.PolicyStub;
import dev.claimsdesk.claims.reading.Topic;
import tools.jackson.databind.JsonNode;

/** Approving a claim, and what comes back from the policy service about its payout. */
@ExtendWith(OutputCaptureExtension.class)
class PayoutIT extends ClaimTestSupport {

    @AfterEach
    void policyServiceBack() {
        POLICIES.set(PolicyStub.State.UP);
    }

    private long claimInReview(ApiClient handler) {
        long id = newClaim(signedIn("amira"));
        assertThat(handler.post("/api/claims/" + id + "/start-review", Map.of()).status()).isEqualTo(200);
        return id;
    }

    private long approvedClaim(ApiClient handler) {
        long id = claimInReview(handler);
        ApiClient.Reply reply = handler.post("/api/claims/" + id + "/decision",
                Map.of("outcome", "APPROVED", "note", "", "amount", new BigDecimal("600")));
        assertThat(reply.status()).isEqualTo(200);
        return id;
    }

    private static void publish(long claim, String value) {
        try (var producer = new KafkaProducer<>(
                Map.<String, Object>of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()),
                new StringSerializer(), new StringSerializer())) {
            producer.send(new ProducerRecord<>("payout.recorded", String.valueOf(claim), value))
                    .get(10, TimeUnit.SECONDS);
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static String payout(long claim, String amount) {
        return """
                {"claimId":%d,"approvedAmount":600.00,"excess":150.00,"coverLimit":10000.00,"amount":%s,\
                "recordedAt":"2026-12-27T10:00:00.123456Z"}""".formatted(claim, amount);
    }

    private static String status(ApiClient client, long id) {
        return client.get("/api/claims/" + id).json().get("summary").get("status").asString();
    }

    /** Waits for the claim to be paid. Messages are read in order, so everything sent before has been handled. */
    private static JsonNode paid(ApiClient client, long id) {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!status(client, id).equals("PAID")) {
            assertThat(System.nanoTime()).as("claim %d is paid in time", id).isLessThan(deadline);
            sleep();
        }
        return client.get("/api/claims/" + id).json();
    }

    private static void sleep() {
        try {
            Thread.sleep(100);
        } catch (InterruptedException interrupted) {
            throw new IllegalStateException(interrupted);
        }
    }

    private static void assertMoney(JsonNode payout, String field, String expected) {
        assertThat(payout.get(field).decimalValue()).as(field).isEqualByComparingTo(new BigDecimal(expected));
    }

    @Test
    void approvingPublishesClaimApproved() {
        ApiClient hana = signedIn("hana");

        long id = approvedClaim(hana);

        var messages = Topic.messages(KAFKA.getBootstrapServers(), "claim.approved", id, 1);
        assertThat(messages).hasSize(1);
        JsonNode message = messages.get(0);
        assertThat(message.get("claimId").asLong()).isEqualTo(id);
        assertThat(message.get("policyNumber").asString()).isEqualTo("HOME-1001");
        assertMoney(message, "approvedAmount", "600");
        // Two decimals on the wire, which a parsed number no longer shows.
        assertThat(jdbc.queryForObject(
                "select payload from claims.outbox where topic = 'claim.approved' and message_key = ?",
                String.class, String.valueOf(id))).contains("\"approvedAmount\":600.00,");
        assertThat(message.get("approvedAt").asString()).endsWith("Z");
        JsonNode shown = hana.get("/api/claims/" + id).json().get("payout");
        assertMoney(shown, "approvedAmount", "600");
        assertThat(shown.get("amountPaid").isNull()).isTrue();
    }

    @Test
    void rejectingPublishesNothing() {
        ApiClient hana = signedIn("hana");
        long id = claimInReview(hana);

        ApiClient.Reply reply = hana.post("/api/claims/" + id + "/decision",
                Map.of("outcome", "REJECTED", "note", "Not covered", "amount", new BigDecimal("600")));

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.json().get("payout").isNull()).isTrue();
        assertThat(jdbc.queryForObject(
                "select count(*) from claims.outbox where topic = 'claim.approved' and message_key = ?",
                Long.class, String.valueOf(id))).isZero();
    }

    @Test
    void aRecordedPayoutMakesTheClaimPaid() {
        ApiClient hana = signedIn("hana");
        long id = approvedClaim(hana);

        publish(id, payout(id, "450.00"));

        JsonNode claim = paid(hana, id);
        assertMoney(claim.get("payout"), "approvedAmount", "600");
        assertMoney(claim.get("payout"), "excess", "150");
        assertMoney(claim.get("payout"), "coverLimit", "10000");
        assertMoney(claim.get("payout"), "amountPaid", "450");
        JsonNode last = claim.get("history").get(claim.get("history").size() - 1);
        assertThat(last.get("status").asString()).isEqualTo("PAID");
        assertThat(last.get("by").asString()).isEqualTo("payouts");
        // No note: notes are sent to the AI as messages between the customer and the handler.
        assertThat(last.get("note").isNull()).isTrue();
    }

    @Test
    void theSamePayoutTwiceChangesNothing() {
        ApiClient hana = signedIn("hana");
        long id = approvedClaim(hana);
        long next = approvedClaim(hana);

        publish(id, payout(id, "450.00"));
        publish(id, payout(id, "999.00"));
        publish(next, payout(next, "450.00"));

        paid(hana, next);
        JsonNode claim = hana.get("/api/claims/" + id).json();
        assertMoney(claim.get("payout"), "amountPaid", "450");
        assertThat(claim.get("history").size()).isEqualTo(4);
    }

    @Test
    void messagesThatFitNoApprovedClaimAreSkipped() {
        ApiClient hana = signedIn("hana");
        long undecided = claimInReview(hana);
        long next = approvedClaim(hana);

        publish(999_999, payout(999_999, "450.00"));
        publish(undecided, payout(undecided, "450.00"));
        publish(next, "not json");
        publish(next, "{}");
        publish(next, payout(next, "450.00"));

        paid(hana, next);
        assertThat(status(hana, undecided)).isEqualTo("IN_REVIEW");
    }

    // Retrying could never store these, and would hold up every payout behind them.
    @ParameterizedTest
    @ValueSource(strings = {"10000000000", "9999999999.999", "-1"})
    void aPayoutWithAFigureThatCannotBeStoredIsSkipped(String amount) {
        ApiClient hana = signedIn("hana");
        long unstorable = approvedClaim(hana);
        long next = approvedClaim(hana);

        publish(unstorable, payout(unstorable, amount));
        publish(next, payout(next, "450.00"));

        paid(hana, next);
        assertThat(status(hana, unstorable)).isEqualTo("APPROVED");
    }

    @Test
    void anApprovedAmountThatDiffersIsLogged(CapturedOutput output) {
        ApiClient hana = signedIn("hana");
        long id = approvedClaim(hana);

        publish(id, payout(id, "450.00").replace("\"approvedAmount\":600.00", "\"approvedAmount\":700.00"));

        // What the policy service recorded is what is paid, so the claim is still marked paid.
        paid(hana, id);
        assertThat(output).contains("Claim " + id + " was approved for 600.00 but its payout says 700.00");
    }

    @Test
    void theHandlerSeesThePayoutBeforeApproving() {
        ApiClient hana = signedIn("hana");
        long id = claimInReview(hana);

        ApiClient.Reply reply = hana.get("/api/claims/" + id + "/payout-quote?amount=600");

        assertThat(reply.status()).isEqualTo(200);
        assertMoney(reply.json(), "approved", "600");
        assertMoney(reply.json(), "excess", "150");
        assertMoney(reply.json(), "coverLimit", "10000");
        assertMoney(reply.json(), "payable", "123.45");
        assertThat(status(hana, id)).isEqualTo("IN_REVIEW");
    }

    @Test
    void aQuoteForMoreThanWasClaimedIs400() {
        ApiClient hana = signedIn("hana");
        long id = claimInReview(hana);

        ApiClient.Reply reply = hana.get("/api/claims/" + id + "/payout-quote?amount=850.51");

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.json().get("field").asString()).isEqualTo("amount");
    }

    @Test
    void customerCannotAskForAQuote() {
        long id = claimInReview(signedIn("hana"));

        assertThat(signedIn("amira").get("/api/claims/" + id + "/payout-quote?amount=600").status()).isEqualTo(403);
    }

    @Test
    void approvingStillWorksWhilePolicyServiceIsDown() {
        ApiClient hana = signedIn("hana");
        long id = claimInReview(hana);
        POLICIES.set(PolicyStub.State.DOWN);

        assertThat(hana.get("/api/claims/" + id + "/payout-quote?amount=600").status()).isEqualTo(503);
        ApiClient.Reply reply = hana.post("/api/claims/" + id + "/decision",
                Map.of("outcome", "APPROVED", "note", "", "amount", new BigDecimal("600")));

        assertThat(reply.status()).isEqualTo(200);
        assertThat(Topic.messages(KAFKA.getBootstrapServers(), "claim.approved", id, 1)).hasSize(1);
    }
}
