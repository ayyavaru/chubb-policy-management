package com.chubb.policy.claims.events;

import com.chubb.policy.claims.domain.OutboxEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Used when {@code claims.events.kafka-enabled=false} (local dev, tests): events are logged and marked published. */
@Component
@ConditionalOnProperty(name = "claims.events.kafka-enabled", havingValue = "false", matchIfMissing = true)
public class LoggingClaimEventPublisher implements ClaimEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LoggingClaimEventPublisher.class);

    @Override
    public void publish(OutboxEvent event) {
        log.info("[events disabled] {} key={} topic={} payload={}",
                event.getEventType(), event.getMessageKey(), event.getTopic(), event.getPayload());
    }
}
