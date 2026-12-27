package dev.claimsdesk.claims.reading;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.claimsdesk.claims.ApiClient;
import dev.claimsdesk.claims.ClaimTestSupport;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class ReadingRequestIT extends ClaimTestSupport {

    private static final String TOPIC = "claim-reading.requested";

    private List<JsonNode> published(long claimId, int expected) {
        return Topic.messages(KAFKA.getBootstrapServers(), TOPIC, claimId, expected);
    }

    private long unsent() {
        return jdbc.queryForObject("select count(*) from claims.outbox where sent_at is null", Long.class);
    }

    @Test
    void filingPublishesOneRequest() {
        long claimId = newClaim(signedIn("amira"));

        List<JsonNode> messages = published(claimId, 1);

        assertThat(messages).hasSize(1);
        JsonNode request = messages.getFirst();
        assertThat(request.get("claimId").asLong()).isEqualTo(claimId);
        assertThat(request.get("reading").asInt()).isEqualTo(1);
        assertThat(request.get("claimedAmount").decimalValue()).isEqualByComparingTo("850.50");
        assertThat(request.get("description").asString()).startsWith("Water leak");
        assertThat(request.get("files").get(0).get("name").asString()).isEqualTo("leak.jpg");
        assertThat(request.get("files").get(0).get("contentType").asString()).isEqualTo("image/jpeg");
        assertThat(request.get("messages").size()).isZero();
        // Only what the reading needs leaves the service: nobody's name or address.
        assertThat(request.toString()).doesNotContain("amira", "HOME-1001", "Jasmine");
    }

    @Test
    void answeringPublishesTheNextReadingWithTheMessages() {
        ApiClient amira = signedIn("amira");
        ApiClient hana = signedIn("hana");
        long claimId = newClaim(amira);
        hana.post("/api/claims/" + claimId + "/start-review", Map.of());
        hana.post("/api/claims/" + claimId + "/decision",
                Map.of("outcome", "NEEDS_INFO", "note", "Please send the quote."));

        ApiClient.Reply answer = amira.postMultipart("/api/claims/" + claimId + "/answer", List.of(
                ApiClient.Part.text("message", "Here it is."),
                ApiClient.Part.file("quote.pdf", "application/pdf", PDF)));
        assertThat(answer.status()).isEqualTo(200);

        List<JsonNode> messages = published(claimId, 2);
        assertThat(messages).hasSize(2);
        JsonNode second = messages.get(1);
        assertThat(second.get("reading").asInt()).isEqualTo(2);
        assertThat(second.get("files").size()).isEqualTo(2);
        assertThat(second.get("messages").get(0).get("from").asString()).isEqualTo("handler");
        assertThat(second.get("messages").get(0).get("text").asString()).isEqualTo("Please send the quote.");
        assertThat(second.get("messages").get(1).get("from").asString()).isEqualTo("customer");
        assertThat(second.get("messages").get(1).get("text").asString()).isEqualTo("Here it is.");
    }

    @Test
    void aFailedFilingPublishesNothing() {
        ApiClient amira = signedIn("amira");
        long before = jdbc.queryForObject("select count(*) from claims.outbox", Long.class);

        ApiClient.Reply reply = file(amira, claimFields(ownPolicyId(amira)),
                ApiClient.Part.file("fake.jpg", "image/jpeg", "not a picture".getBytes()));

        assertThat(reply.status()).isEqualTo(415);
        assertThat(jdbc.queryForObject("select count(*) from claims.outbox", Long.class)).isEqualTo(before);
    }

    @Test
    void filingSucceedsWhileKafkaIsDown() {
        ApiClient amira = signedIn("amira");
        await().atMost(Duration.ofSeconds(30)).until(() -> unsent() == 0);
        KAFKA.getDockerClient().pauseContainerCmd(KAFKA.getContainerId()).exec();
        long claimId;
        try {
            claimId = newClaim(amira);
            assertThat(unsent()).isEqualTo(1);
        } finally {
            KAFKA.getDockerClient().unpauseContainerCmd(KAFKA.getContainerId()).exec();
        }

        await().atMost(Duration.ofSeconds(60)).until(() -> unsent() == 0);
        assertThat(published(claimId, 1)).isNotEmpty();
    }
}
