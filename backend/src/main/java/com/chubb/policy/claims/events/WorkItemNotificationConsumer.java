package com.chubb.policy.claims.events;

import com.chubb.policy.claims.infrastructure.ProcessedEventStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reference consumer for stage hand-offs. In production this lives in a separate notification /
 * work-queue service (email, Teams, task inbox). It shows the required consumer pattern:
 * idempotent processing keyed by eventId, failures routed to the DLT by the shared error handler.
 */
@Component
@ConditionalOnProperty(name = "claims.events.kafka-enabled", havingValue = "true")
public class WorkItemNotificationConsumer {

    private static final Logger log = LoggerFactory.getLogger(WorkItemNotificationConsumer.class);
    private static final String CONSUMER = "work-item-notifier";

    private final ObjectMapper objectMapper;
    private final ProcessedEventStore processedEvents;

    public WorkItemNotificationConsumer(ObjectMapper objectMapper, ProcessedEventStore processedEvents) {
        this.objectMapper = objectMapper;
        this.processedEvents = processedEvents;
    }

    @KafkaListener(topics = "${claims.events.work-item-topic:chubb.claims.work-items.v1}", groupId = CONSUMER)
    @Transactional
    public void onWorkItem(ConsumerRecord<String, String> record) throws Exception {
        ClaimWorkItemEvent event = objectMapper.readValue(record.value(), ClaimWorkItemEvent.class);
        if (!processedEvents.markProcessed(event.eventId(), CONSUMER)) {
            log.debug("Duplicate work item {} ignored", event.eventId());
            return;
        }
        log.info("Notify {}: claim {} is waiting at {}{} — due by {}", event.assignedRoles(), event.claimNumber(),
                event.stage(), event.rework() ? " (rework from " + event.returnedFrom() + ", " + event.reasonCode() + ")" : "",
                event.dueBy());
    }
}
