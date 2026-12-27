package dev.claimsdesk.claims.reading;

import java.time.Instant;
import tools.jackson.databind.JsonNode;

/** The newest reading of a claim, as the handler sees it. NONE: the claim was never sent to be read. */
record ReadingView(String status, Instant requestedAt, String failure, JsonNode result) {
}
