package com.chubb.policy.claims.events;

import com.chubb.policy.claims.domain.OutboxEvent;

/** Delivers one outbox row to the message broker. Must throw if delivery is not confirmed. */
public interface ClaimEventPublisher {
    void publish(OutboxEvent event) throws Exception;
}
