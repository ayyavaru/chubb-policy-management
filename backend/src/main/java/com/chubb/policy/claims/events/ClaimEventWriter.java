package com.chubb.policy.claims.events;

import com.chubb.policy.claims.application.Actor;
import com.chubb.policy.claims.application.ClaimsProperties;
import com.chubb.policy.claims.domain.Claim;
import com.chubb.policy.claims.domain.OutboxEvent;
import com.chubb.policy.claims.infrastructure.OutboxEventRepository;
import com.chubb.policy.claims.workflow.ClaimStatus;
import com.chubb.policy.claims.workflow.Transition;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Writes events to the outbox inside the caller's transaction. Never talks to Kafka directly — that
 * is the relay's job — so a broker outage can never fail or partially apply a claim action.
 */
@Component
public class ClaimEventWriter {

    private final OutboxEventRepository outbox;
    private final ObjectMapper objectMapper;
    private final ClaimsProperties properties;

    public ClaimEventWriter(OutboxEventRepository outbox, ObjectMapper objectMapper, ClaimsProperties properties) {
        this.outbox = outbox;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordTransition(Claim claim, Transition t, Actor actor, String reasonCode, String comment) {
        Instant now = Instant.now();
        ClaimEventType type = ClaimEventType.of(t);
        ClaimLifecycleEvent lifecycle = new ClaimLifecycleEvent(UUID.randomUUID(), type,
                ClaimLifecycleEvent.SCHEMA_VERSION, now, claim.getId(), claim.getClaimNumber(),
                claim.getPolicyNumber(), claim.getLineOfBusiness(), t.fromStatus(), t.fromStage(),
                t.toStatus(), t.toStage(), claim.getReworkCount(), reasonCode, comment, actor.userId(),
                actor.rolesAsString(), claim.getCurrency(), claim.getClaimedAmount(), claim.getAssessedAmount(),
                claim.getApprovedAmount(), claim.getSettledAmount(), claim.getPaymentReference());
        append(claim, lifecycle.eventId(), type.name(), properties.events().lifecycleTopic(), lifecycle);

        // Hand-off to the next team whenever the claim lands in a work queue.
        if (t.toStatus().isPending() || t.toStatus() == ClaimStatus.REWORK_REQUIRED) {
            boolean rework = t.toStatus() == ClaimStatus.REWORK_REQUIRED;
            ClaimWorkItemEvent workItem = new ClaimWorkItemEvent(UUID.randomUUID(), ClaimWorkItemEvent.TYPE,
                    1, now, claim.getId(), claim.getClaimNumber(), t.toStage(), t.toStage().ownerRoles(),
                    rework, rework ? t.fromStage() : null, rework ? reasonCode : null,
                    now.plus(properties.workflow().slaFor(t.toStage())));
            append(claim, workItem.eventId(), ClaimWorkItemEvent.TYPE, properties.events().workItemTopic(), workItem);
        }
    }

    private void append(Claim claim, UUID eventId, String type, String topic, Object payload) {
        try {
            outbox.save(new OutboxEvent(eventId, claim.getId(), type, topic, claim.getId().toString(),
                    objectMapper.writeValueAsString(payload)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialise " + type + " for claim " + claim.getClaimNumber(), e);
        }
    }
}
