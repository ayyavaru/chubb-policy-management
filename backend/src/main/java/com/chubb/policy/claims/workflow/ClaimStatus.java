package com.chubb.policy.claims.workflow;

import java.util.Optional;

/**
 * Lifecycle status of a claim. Each {@code PENDING_*} status means "waiting for the owner of that
 * stage". {@link #REWORK_REQUIRED} is stage-independent: the claim's current stage says who must do
 * the rework.
 */
public enum ClaimStatus {
    PENDING_DOCUMENT_VERIFICATION(WorkflowStage.DOCUMENT_VERIFICATION, false),
    PENDING_ASSESSMENT(WorkflowStage.ASSESSMENT, false),
    PENDING_APPROVAL(WorkflowStage.APPROVAL, false),
    PENDING_SETTLEMENT(WorkflowStage.SETTLEMENT, false),
    REWORK_REQUIRED(null, false),
    SETTLED(null, true),
    REJECTED(null, true),
    WITHDRAWN(null, true);

    private final WorkflowStage pendingStage;
    private final boolean terminal;

    ClaimStatus(WorkflowStage pendingStage, boolean terminal) {
        this.pendingStage = pendingStage;
        this.terminal = terminal;
    }

    public boolean isTerminal() {
        return terminal;
    }

    public boolean isPending() {
        return pendingStage != null;
    }

    /** The stage this status is waiting on, for {@code PENDING_*} statuses only. */
    public Optional<WorkflowStage> pendingStage() {
        return Optional.ofNullable(pendingStage);
    }

    /** The status a claim enters when it arrives at {@code stage} in the normal forward flow. */
    public static ClaimStatus pendingFor(WorkflowStage stage) {
        for (ClaimStatus status : values()) {
            if (status.pendingStage == stage) {
                return status;
            }
        }
        throw new IllegalArgumentException("No pending status exists for stage " + stage);
    }
}
