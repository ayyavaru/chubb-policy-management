package com.chubb.policy.claims.workflow;

import java.util.Objects;

/** Result of applying an action: where the claim goes next. */
public record Transition(
        ClaimAction action,
        ClaimStatus fromStatus,
        WorkflowStage fromStage,
        ClaimStatus toStatus,
        WorkflowStage toStage) {

    public Transition {
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(toStatus, "toStatus");
        Objects.requireNonNull(toStage, "toStage");
    }
}
