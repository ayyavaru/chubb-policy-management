package com.chubb.policy.claims.events;

import com.chubb.policy.claims.workflow.ClaimRole;
import com.chubb.policy.claims.workflow.WorkflowStage;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Stage-to-stage hand-off. Published on {@code chubb.claims.work-items.v1} whenever a claim lands in
 * a queue, telling the owning team that work is waiting (and whether it is rework).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ClaimWorkItemEvent(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        UUID claimId,
        String claimNumber,
        WorkflowStage stage,
        Set<ClaimRole> assignedRoles,
        boolean rework,
        WorkflowStage returnedFrom,
        String reasonCode,
        Instant dueBy) {

    public static final String TYPE = "CLAIM_WORK_ITEM_CREATED";
}
