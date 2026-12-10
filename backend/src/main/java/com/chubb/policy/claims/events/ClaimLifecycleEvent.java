package com.chubb.policy.claims.events;

import com.chubb.policy.claims.workflow.ClaimStatus;
import com.chubb.policy.claims.workflow.WorkflowStage;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Event-carried state transfer: consumers (notifications, payments, analytics, policy service) get
 * everything they need without calling back. Kafka key = claimId, so all events of one claim are
 * ordered on one partition.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ClaimLifecycleEvent(
        UUID eventId,
        ClaimEventType eventType,
        int schemaVersion,
        Instant occurredAt,
        UUID claimId,
        String claimNumber,
        String policyNumber,
        String lineOfBusiness,
        ClaimStatus previousStatus,
        WorkflowStage previousStage,
        ClaimStatus status,
        WorkflowStage stage,
        int reworkCount,
        String reasonCode,
        String comment,
        String actorId,
        String actorRoles,
        String currency,
        BigDecimal claimedAmount,
        BigDecimal assessedAmount,
        BigDecimal approvedAmount,
        BigDecimal settledAmount,
        String paymentReference) {

    public static final int SCHEMA_VERSION = 1;
}
