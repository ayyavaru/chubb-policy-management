package com.chubb.policy.claims.workflow;

import java.util.Map;
import java.util.Optional;

/**
 * Four-eyes controls. The same person may not perform two consecutive control steps on one claim:
 * <ul>
 *   <li>the registrant cannot verify the documents of their own claim;</li>
 *   <li>the assessor cannot approve the amount they assessed;</li>
 *   <li>the approver cannot release payment on a claim they approved.</li>
 * </ul>
 */
public final class SegregationOfDuties {

    private static final Map<WorkflowStage, WorkflowStage> CONFLICTS = Map.of(
            WorkflowStage.DOCUMENT_VERIFICATION, WorkflowStage.REGISTRATION,
            WorkflowStage.APPROVAL, WorkflowStage.ASSESSMENT,
            WorkflowStage.SETTLEMENT, WorkflowStage.APPROVAL);

    private SegregationOfDuties() {}

    /**
     * @param lastActorByStage the user who most recently completed each stage of this claim
     * @throws StageAccessDeniedException if {@code actorId} completed the conflicting stage
     */
    public static void check(WorkflowStage stage, String actorId, Map<WorkflowStage, String> lastActorByStage) {
        Optional.ofNullable(CONFLICTS.get(stage))
                .filter(conflicting -> actorId.equalsIgnoreCase(lastActorByStage.getOrDefault(conflicting, "")))
                .ifPresent(conflicting -> {
                    throw new StageAccessDeniedException("Segregation of duties: " + actorId + " completed "
                            + conflicting + " on this claim and cannot also complete " + stage);
                });
    }
}
