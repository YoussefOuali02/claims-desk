package dev.claimsdesk.claims.claim;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import dev.claimsdesk.claims.ApiClient;
import dev.claimsdesk.claims.ClaimTestSupport;
import dev.claimsdesk.claims.PolicyStub;

/** What the claims service does with the policy service, here a stand-in that can be switched off. */
class PolicyIT extends ClaimTestSupport {

    private static final String UNAVAILABLE = "The policy service is not answering. Try again later.";

    @AfterEach
    void policyServiceBack() {
        POLICIES.set(PolicyStub.State.UP);
    }

    @Test
    void customerSeesOwnPoliciesWithExcessAndLimit() {
        ApiClient.Reply reply = signedIn("amira").get("/api/policies");

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.json().size()).isEqualTo(1);
        var policy = reply.json().get(0);
        assertThat(policy.get("number").asString()).isEqualTo("HOME-1001");
        assertThat(policy.get("excess").decimalValue()).isEqualByComparingTo(new BigDecimal("150"));
        assertThat(policy.get("coverLimit").decimalValue()).isEqualByComparingTo(new BigDecimal("10000"));
        assertThat(policy.has("id")).isFalse();
        assertThat(policy.has("holder")).isFalse();
    }

    @Test
    void filingKeepsACopyOfThePolicyOnTheClaim() {
        long claim = newClaim(signedIn("amira"));

        var row = jdbc.queryForMap("select * from claims.claim where id = ?", claim);
        assertThat(row).containsEntry("policy_number", "HOME-1001")
                .containsEntry("policy_address", "12 Jasmine Street, Sample Town");
        assertThat(row.get("policy_start")).hasToString(LocalDate.now().minusYears(1).toString());
        assertThat(row.get("policy_end")).hasToString(LocalDate.now().plusYears(1).toString());
    }

    @Test
    void someoneElsesPolicyIs404LikeOneThatDoesNotExist() {
        ApiClient amira = signedIn("amira");

        assertThat(file(amira, claimFields("HOME-1002")).status()).isEqualTo(404);
        assertThat(file(amira, claimFields("HOME-9999")).status()).isEqualTo(404);
    }

    @Test
    void somethingThatIsNotAPolicyNumberIs400() {
        ApiClient.Reply reply = file(signedIn("amira"), claimFields("../payout-quote"));

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.json().get("field").asString()).isEqualTo("policyNumber");
    }

    @Test
    void theFirstDayOfThePolicyIsCovered() {
        Map<String, Object> claim = claimFields("HOME-1001");
        claim.put("incidentDate", LocalDate.now().minusYears(1).toString());

        assertThat(file(signedIn("amira"), claim).status()).isEqualTo(201);
    }

    @Test
    void filingWhilePolicyServiceIsDownIs503AndSavesNothing() throws IOException {
        ApiClient amira = signedIn("amira");
        long claimsBefore = claimCount();
        long filesBefore = storedFileCount();
        POLICIES.set(PolicyStub.State.DOWN);

        ApiClient.Reply reply = file(amira, claimFields("HOME-1001"),
                ApiClient.Part.file("leak.jpg", "image/jpeg", JPEG));

        assertThat(reply.status()).isEqualTo(503);
        assertThat(reply.json().get("detail").asString()).isEqualTo(UNAVAILABLE);
        assertThat(claimCount()).isEqualTo(claimsBefore);
        assertThat(storedFileCount()).isEqualTo(filesBefore);
    }

    @Test
    void aPolicyServiceThatHangsIs503() {
        ApiClient amira = signedIn("amira");
        POLICIES.set(PolicyStub.State.HANGING);

        assertThat(file(amira, claimFields("HOME-1001")).status()).isEqualTo(503);
    }

    @Test
    void policiesCannotBeListedWhilePolicyServiceIsDown() {
        ApiClient amira = signedIn("amira");
        POLICIES.set(PolicyStub.State.DOWN);

        ApiClient.Reply reply = amira.get("/api/policies");

        assertThat(reply.status()).isEqualTo(503);
        assertThat(reply.json().get("detail").asString()).isEqualTo(UNAVAILABLE);
    }

    @Test
    void aClaimCanBeReadWhilePolicyServiceIsDown() {
        ApiClient amira = signedIn("amira");
        long claim = newClaim(amira);
        POLICIES.set(PolicyStub.State.DOWN);

        ApiClient.Reply reply = amira.get("/api/claims/" + claim);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.json().get("policy").get("number").asString()).isEqualTo("HOME-1001");
        assertThat(reply.json().get("policy").get("address").asString()).isEqualTo("12 Jasmine Street, Sample Town");
    }
}
