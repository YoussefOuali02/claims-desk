package dev.claimsdesk.claims.reading;

import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Publishes the waiting messages, oldest first. A row is marked sent only after Kafka confirms it, so a
 * message can be sent twice but never lost. The receiver recognises a repeat by its request id.
 */
@Component
class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;

    OutboxRelay(OutboxRepository outbox, KafkaTemplate<String, String> kafka) {
        this.outbox = outbox;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelay = 500)
    void publish() {
        for (OutboxMessage message : outbox.findTop50BySentAtIsNullOrderById()) {
            try {
                kafka.send(message.getTopic(), message.getMessageKey(), message.getPayload())
                        .get(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                // Stop here, so that later messages do not overtake this one.
                log.warn("Kafka did not take a message, will try again: {}", e.getMessage());
                return;
            }
            message.markSent();
            outbox.save(message);
        }
    }
}
