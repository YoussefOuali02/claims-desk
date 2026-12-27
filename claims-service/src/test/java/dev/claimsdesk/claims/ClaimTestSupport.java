package dev.claimsdesk.claims;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Shortcuts for tests that need a claim to exist. */
public abstract class ClaimTestSupport extends IntegrationTest {

    protected static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3, 4};
    protected static final byte[] PDF = "%PDF-1.7\nquote".getBytes();

    @Autowired
    protected JdbcTemplate jdbc;

    protected String ownPolicy(ApiClient customer) {
        return customer.get("/api/policies").json().get(0).get("number").asString();
    }

    protected Map<String, Object> claimFields(String policyNumber) {
        Map<String, Object> claim = new LinkedHashMap<>();
        claim.put("policyNumber", policyNumber);
        claim.put("incidentDate", LocalDate.now().minusDays(3).toString());
        claim.put("description", "Water leak under the kitchen sink damaged the cabinet.");
        claim.put("claimedAmount", new BigDecimal("850.50"));
        return claim;
    }

    protected ApiClient.Reply file(ApiClient client, Map<String, Object> claim, ApiClient.Part... files) {
        List<ApiClient.Part> parts = new ArrayList<>();
        parts.add(ApiClient.Part.json("claim", claim));
        parts.addAll(List.of(files));
        return client.postMultipart("/api/claims", parts);
    }

    /** Files a valid claim with one photo and returns its id. */
    protected long newClaim(ApiClient customer) {
        ApiClient.Reply reply = file(customer, claimFields(ownPolicy(customer)),
                ApiClient.Part.file("leak.jpg", "image/jpeg", JPEG));
        assertThat(reply.status()).isEqualTo(201);
        return reply.json().get("summary").get("id").asLong();
    }

    protected long claimCount() {
        return jdbc.queryForObject("select count(*) from claims.claim", Long.class);
    }

    protected long storedFileCount() throws IOException {
        Path directory = Path.of("target/test-uploads");
        if (!Files.exists(directory)) {
            return 0;
        }
        try (var files = Files.list(directory)) {
            return files.count();
        }
    }
}
