package dev.claimsdesk.claims.reading;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the AI service is sent. It carries no name, username or address. */
record ReadingRequest(UUID requestId, Long claimId, int reading, LocalDate incidentDate, LocalDate filedOn,
        BigDecimal claimedAmount, String description, List<Message> messages, List<FileRef> files) {

    /** A note from the handler or an answer from the customer. */
    record Message(String from, String text) {
    }

    record FileRef(Long id, String name, String contentType) {
    }
}
