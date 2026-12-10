package com.chubb.policy.claims.events;

import com.chubb.policy.claims.application.ClaimsProperties;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Topic layout
 * <pre>
 * chubb.claims.lifecycle.v1        every state change          key=claimId   consumers: notifications, payments, analytics
 * chubb.claims.work-items.v1       hand-off to next stage      key=claimId   consumers: work-queue / notification service
 * chubb.claims.work-items.v1.DLT   poison messages after retries
 * </pre>
 */
@Configuration
@ConditionalOnProperty(name = "claims.events.kafka-enabled", havingValue = "true")
public class KafkaTopicsConfiguration {

    @Bean
    NewTopic claimLifecycleTopic(ClaimsProperties p) {
        return TopicBuilder.name(p.events().lifecycleTopic())
                .partitions(p.events().topicPartitions()).replicas(p.events().topicReplicas()).build();
    }

    @Bean
    NewTopic claimWorkItemTopic(ClaimsProperties p) {
        return TopicBuilder.name(p.events().workItemTopic())
                .partitions(p.events().topicPartitions()).replicas(p.events().topicReplicas()).build();
    }

    @Bean
    NewTopic claimWorkItemDeadLetterTopic(ClaimsProperties p) {
        return TopicBuilder.name(p.events().workItemTopic() + ".DLT")
                .partitions(p.events().topicPartitions()).replicas(p.events().topicReplicas()).build();
    }

    /** Three retries one second apart, then the record goes to {@code <topic>.DLT} (same partition). */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        return new DefaultErrorHandler(new DeadLetterPublishingRecoverer(template), new FixedBackOff(1000L, 3L));
    }
}
