package dev.claimsdesk.claims.payout;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** The topics shared with the policy service. This service creates all three. */
@Configuration
class PayoutTopics {

    static final String APPROVED = "claim.approved";
    static final String RECORDED = "payout.recorded";
    /** Approvals the policy service could not use. */
    static final String APPROVED_DEAD = "claim.approved.dead";

    @Bean
    NewTopic approvedTopic() {
        return TopicBuilder.name(APPROVED).partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic recordedTopic() {
        return TopicBuilder.name(RECORDED).partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic approvedDeadTopic() {
        return TopicBuilder.name(APPROVED_DEAD).partitions(1).replicas(1).build();
    }
}
