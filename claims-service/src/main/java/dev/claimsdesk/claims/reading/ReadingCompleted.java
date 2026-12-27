package dev.claimsdesk.claims.reading;

import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** What the AI service sends back. The result is stored as it came; only the web page looks inside. */
record ReadingCompleted(UUID requestId, ClaimReading.Status status, String failure, JsonNode result) {
}
