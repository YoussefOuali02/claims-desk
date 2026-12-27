package dev.claimsdesk.claims.claim;

import static org.assertj.core.api.Assertions.assertThat;

import dev.claimsdesk.claims.ApiClient;
import dev.claimsdesk.claims.ClaimTestSupport;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AnswerIT extends ClaimTestSupport {

    private long claimNeedingInfo(ApiClient owner) {
        long id = newClaim(owner);
        ApiClient hana = signedIn("hana");
        hana.post("/api/claims/" + id + "/start-review", Map.of());
        ApiClient.Reply asked = hana.post("/api/claims/" + id + "/decision",
                Map.of("outcome", "NEEDS_INFO", "note", "Please send the plumber's quote."));
        assertThat(asked.status()).isEqualTo(200);
        return id;
    }

    private ApiClient.Reply answer(ApiClient client, long id, String message, ApiClient.Part... files) {
        var parts = new java.util.ArrayList<ApiClient.Part>();
        parts.add(ApiClient.Part.text("message", message));
        parts.addAll(List.of(files));
        return client.postMultipart("/api/claims/" + id + "/answer", parts);
    }

    @Test
    void answerReturnsClaimToInReview() {
        ApiClient amira = signedIn("amira");
        long id = claimNeedingInfo(amira);

        ApiClient.Reply reply = answer(amira, id, "Here is the quote — 850 €.",
                ApiClient.Part.file("quote.pdf", "application/pdf", PDF));

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.json().get("summary").get("status").asString()).isEqualTo("IN_REVIEW");
        assertThat(reply.json().get("files").size()).isEqualTo(2);
        var last = reply.json().get("history").get(3);
        assertThat(last.get("note").asString()).isEqualTo("Here is the quote — 850 €.");
        assertThat(last.get("by").asString()).isEqualTo("amira");
    }

    @Test
    void answerWhenNotNeedsInfoIs409() {
        ApiClient amira = signedIn("amira");
        long id = newClaim(amira);

        assertThat(answer(amira, id, "Extra detail").status()).isEqualTo(409);
    }

    /** A browser sends each line break as two characters; the box counts it as one. */
    @Test
    void anAnswerThatFitsTheBoxIsAcceptedWithItsLineBreaks() {
        ApiClient amira = signedIn("amira");
        long id = claimNeedingInfo(amira);
        String typed = ("123456789\n").repeat(199) + "1234567890";
        assertThat(typed).hasSize(2000);

        ApiClient.Reply reply = answer(amira, id, typed.replace("\n", "\r\n"));

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.json().get("history").get(3).get("note").asString()).isEqualTo(typed);
    }

    @Test
    void emptyMessageIs400() {
        ApiClient amira = signedIn("amira");
        long id = claimNeedingInfo(amira);

        ApiClient.Reply reply = answer(amira, id, "   ");

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.json().get("field").asString()).isEqualTo("message");
    }

    @Test
    void badAttachmentKeepsTheClaimWaiting() {
        ApiClient amira = signedIn("amira");
        long id = claimNeedingInfo(amira);

        ApiClient.Reply reply = answer(amira, id, "Attached.",
                ApiClient.Part.file("quote.pdf", "application/pdf", "not a pdf".getBytes()));

        assertThat(reply.status()).isEqualTo(415);
        var claim = amira.get("/api/claims/" + id).json();
        assertThat(claim.get("summary").get("status").asString()).isEqualTo("NEEDS_INFO");
        assertThat(claim.get("files").size()).isEqualTo(1);
    }

    @Test
    void otherCustomerIs404() {
        long id = claimNeedingInfo(signedIn("amira"));

        assertThat(answer(signedIn("karim"), id, "Not mine").status()).isEqualTo(404);
    }

    @Test
    void handlerCannotAnswer() {
        long id = claimNeedingInfo(signedIn("amira"));

        assertThat(answer(signedIn("hana"), id, "Answering myself").status()).isEqualTo(403);
    }
}
