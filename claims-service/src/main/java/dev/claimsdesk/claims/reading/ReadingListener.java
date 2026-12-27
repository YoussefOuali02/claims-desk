package dev.claimsdesk.claims.reading;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.backoff.ExponentialBackOff;
import tools.jackson.core.JacksonException;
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

    /**
     * A message that cannot be understood is logged and skipped. Anything else, such as the database being
     * away, is tried again until it works, so that no result is lost.
     */
    @Bean
    static DefaultErrorHandler readingErrorHandler() {
        ExponentialBackOff backOff = new ExponentialBackOff(1000, 2);
        backOff.setMaxInterval(30_000);
        DefaultErrorHandler handler = new DefaultErrorHandler(backOff);
        handler.addNotRetryableExceptions(JacksonException.class, IllegalArgumentException.class);
        return handler;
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
