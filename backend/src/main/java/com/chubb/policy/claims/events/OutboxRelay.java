package com.chubb.policy.claims.events;

import com.chubb.policy.claims.application.ClaimsProperties;
import com.chubb.policy.claims.domain.OutboxEvent;
import com.chubb.policy.claims.infrastructure.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Polls the outbox and forwards events in creation order. Delivery is at-least-once: if the process
 * dies after Kafka acknowledges but before the row is marked, the event is re-sent and consumers
 * de-duplicate by {@code eventId}. Rows that keep failing stop being retried after
 * {@code relay-max-attempts} and are visible via {@code last_error} for operations.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository outbox;
    private final ClaimEventPublisher publisher;
    private final ClaimsProperties properties;

    public OutboxRelay(OutboxEventRepository outbox, ClaimEventPublisher publisher, ClaimsProperties properties) {
        this.outbox = outbox;
        this.publisher = publisher;
        this.properties = properties;
    }

    @Scheduled(initialDelayString = "${claims.events.relay-initial-delay:PT5S}",
            fixedDelayString = "${claims.events.relay-interval:PT2S}")
    @Transactional
    public void relay() {
        List<OutboxEvent> batch = outbox.lockNextBatch(properties.events().relayMaxAttempts(),
                PageRequest.of(0, properties.events().relayBatchSize()));
        for (OutboxEvent event : batch) {
            try {
                publisher.publish(event);
                event.markPublished();
            } catch (Exception e) {
                event.markFailed(e.getMessage());
                log.warn("Outbox publish failed for {} {} (attempt {}): {}",
                        event.getEventType(), event.getId(), event.getAttempts(), e.getMessage());
                // Stop here to preserve per-claim ordering; the remaining rows go next cycle.
                break;
            }
        }
    }
}
