package dev.claimsdesk.claims.messaging;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.backoff.ExponentialBackOff;

import tools.jackson.core.JacksonException;

/** How this service sends and receives: the outbox on a timer, and one rule for messages that fail. */
@Configuration
@EnableScheduling
class Messaging {

    /**
     * A message that cannot be understood is logged and skipped. Anything else, such as the database being
     * away, is tried again until it works, so that nothing is lost.
     */
    @Bean
    DefaultErrorHandler listenerErrorHandler() {
        ExponentialBackOff backOff = new ExponentialBackOff(1000, 2);
        backOff.setMaxInterval(30_000);
        DefaultErrorHandler handler = new DefaultErrorHandler(backOff);
        handler.addNotRetryableExceptions(JacksonException.class, IllegalArgumentException.class);
        return handler;
    }
}
