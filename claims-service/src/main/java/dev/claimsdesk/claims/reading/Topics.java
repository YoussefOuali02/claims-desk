package dev.claimsdesk.claims.reading;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The two topics shared with the AI service. */
@Configuration
@EnableScheduling
class Topics {

    static final String REQUESTED = "claim-reading.requested";
    static final String COMPLETED = "claim-reading.completed";

    @Bean
    NewTopic requestedTopic() {
        return TopicBuilder.name(REQUESTED).partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic completedTopic() {
        return TopicBuilder.name(COMPLETED).partitions(1).replicas(1).build();
    }
}
