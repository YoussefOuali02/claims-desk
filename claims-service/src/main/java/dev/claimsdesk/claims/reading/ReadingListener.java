package dev.claimsdesk.claims.reading;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Saves the readings that come back from the AI service. */
@Configuration
class ReadingListener {

    private static final Logger log = LoggerFactory.getLogger(ReadingListener.class);

    private final ClaimReadingRepository readings;
    private final JsonMapper json;

    ReadingListener(ClaimReadingRepository readings, JsonMapper json) {
        this.readings = readings;
        this.json = json;
    }

    @KafkaListener(topics = Topics.COMPLETED)
    @Transactional
    public void completed(String payload) {
        ReadingCompleted message = json.readValue(payload, ReadingCompleted.class);
        if (message.requestId() == null || message.status() == null
                || message.status() == ClaimReading.Status.WAITING) {
            throw new IllegalArgumentException("A result needs a request id and a final status");
        }
        readings.findById(message.requestId()).ifPresentOrElse(
                reading -> reading.complete(message.status(), message.failure(),
                        message.result() == null || message.result().isNull()
                                ? null
                                : json.writeValueAsString(message.result())),
                () -> log.warn("A result arrived for a request this service never made: {}", message.requestId()));
    }
}
