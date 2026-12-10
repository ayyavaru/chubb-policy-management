package com.chubb.policy.claims.workflow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Single source of truth for which workflow transitions are legal.
 *
 * <p>Pure Java (no Spring, no JPA) so the rules can be unit-tested exhaustively and reused by the
 * API to tell the UI which actions the current user may take.
 *
 * <h2>Transition table</h2>
 * <pre>
 * Action             From                                         Actor owns   To
 * -----------------  -------------------------------------------  -----------  ------------------------------------
 * SUBMIT             (new)                                        REGISTRATION PENDING_DOCUMENT_VERIFICATION
 * COMPLETE_STAGE     PENDING_X, or REWORK_REQUIRED@X (X≠REG)      X            PENDING_next(X)  | SETTLED if X=SETTLEMENT
 * RETURN_FOR_REWORK  PENDING_X, or REWORK_REQUIRED@X (X≠REG)      X            REWORK_REQUIRED@T  (T before X, limit applies)
 * RESUBMIT           REWORK_REQUIRED@REGISTRATION                 REGISTRATION PENDING_DOCUMENT_VERIFICATION
 * REJECT             PENDING_X / REWORK_REQUIRED@X, X∈{DV,AS,AP}  X            REJECTED
 * WITHDRAW           any non-terminal before SETTLEMENT           initiator    WITHDRAWN
 * REOPEN             REJECTED                                     manager      REWORK_REQUIRED@REGISTRATION
 * </pre>
 *
 * <p>Re-entry rule: after rework at stage T the claim re-runs every stage after T in order. A claim
 * returned from APPROVAL to REGISTRATION is therefore verified and assessed again before it comes
 * back to approval — new evidence is never approved unseen.
 */
public final class ClaimStateMachine {

    private static final Set<WorkflowStage> REJECTABLE_STAGES =
            EnumSet.of(WorkflowStage.DOCUMENT_VERIFICATION, WorkflowStage.ASSESSMENT, WorkflowStage.APPROVAL);

    private final int maxReworkCycles;

    public ClaimStateMachine(int maxReworkCycles) {
        if (maxReworkCycles < 1) {
            throw new IllegalArgumentException("maxReworkCycles must be at least 1");
        }
        this.maxReworkCycles = maxReworkCycles;
    }

    public int maxReworkCycles() {
        return maxReworkCycles;
    }

    /** Snapshot of the parts of a claim the rules depend on. */
    public record State(ClaimStatus status, WorkflowStage stage, int reworkCount) {}

    /** Transition for a brand-new claim. */
    public Transition submit(Set<ClaimRole> roles) {
        requireOwner(WorkflowStage.REGISTRATION, roles, ClaimAction.SUBMIT);
        return new Transition(ClaimAction.SUBMIT, null, WorkflowStage.REGISTRATION,
                ClaimStatus.PENDING_DOCUMENT_VERIFICATION, WorkflowStage.DOCUMENT_VERIFICATION);
    }

    /**
     * Validates and computes a transition for an existing claim.
     *
     * @param reworkTarget required for {@link ClaimAction#RETURN_FOR_REWORK}, ignored otherwise
     */
    public Transition apply(State state, ClaimAction action, Set<ClaimRole> roles, WorkflowStage reworkTarget) {
        ClaimStatus status = state.status();
        WorkflowStage stage = state.stage();

        return switch (action) {
            case SUBMIT -> throw violation("ALREADY_SUBMITTED", "Claim has already been submitted");

            case COMPLETE_STAGE -> {
                requireActionableAt(state, action);
                requireOwner(stage, roles, action);
                yield stage.next()
                        .map(next -> new Transition(action, status, stage, ClaimStatus.pendingFor(next), next))
                        .orElseGet(() -> new Transition(action, status, stage, ClaimStatus.SETTLED, stage));
            }

            case RETURN_FOR_REWORK -> {
                requireActionableAt(state, action);
                requireOwner(stage, roles, action);
                if (reworkTarget == null) {
                    throw violation("REWORK_TARGET_REQUIRED", "A target stage is required to return a claim for rework");
                }
                if (!reworkTarget.isBefore(stage)) {
                    throw violation("INVALID_REWORK_TARGET",
                            "Claims can only be returned to an earlier stage than " + stage + "; got " + reworkTarget);
                }
                if (state.reworkCount() >= maxReworkCycles) {
                    throw violation("REWORK_LIMIT_REACHED", "Claim has been returned " + state.reworkCount()
                            + " times (limit " + maxReworkCycles + "). It must now be completed or rejected.");
                }
                yield new Transition(action, status, stage, ClaimStatus.REWORK_REQUIRED, reworkTarget);
            }

            case RESUBMIT -> {
                if (status != ClaimStatus.REWORK_REQUIRED || stage != WorkflowStage.REGISTRATION) {
                    throw violation("NOT_AWAITING_RESUBMISSION",
                            "Only claims returned to REGISTRATION can be resubmitted (current: " + status + " at " + stage + ")");
                }
                requireOwner(WorkflowStage.REGISTRATION, roles, action);
                yield new Transition(action, status, stage,
                        ClaimStatus.PENDING_DOCUMENT_VERIFICATION, WorkflowStage.DOCUMENT_VERIFICATION);
            }

            case REJECT -> {
                requireActionableAt(state, action);
                if (!REJECTABLE_STAGES.contains(stage)) {
                    throw violation("REJECTION_NOT_ALLOWED_AT_STAGE",
                            "Claims cannot be rejected at " + stage + "; return them for rework instead");
                }
                requireOwner(stage, roles, action);
                yield new Transition(action, status, stage, ClaimStatus.REJECTED, stage);
            }

            case WITHDRAW -> {
                if (status.isTerminal() || stage == WorkflowStage.SETTLEMENT) {
                    throw violation("WITHDRAWAL_NOT_ALLOWED",
                            "Claims can only be withdrawn before settlement (current: " + status + ")");
                }
                if (!roles.contains(ClaimRole.CLAIM_INITIATOR)) {
                    throw denied(action, "CLAIM_INITIATOR");
                }
                yield new Transition(action, status, stage, ClaimStatus.WITHDRAWN, stage);
            }

            case REOPEN -> {
                if (status != ClaimStatus.REJECTED) {
                    throw violation("NOT_REJECTED", "Only rejected claims can be reopened");
                }
                if (!roles.contains(ClaimRole.CLAIMS_MANAGER)) {
                    throw denied(action, "CLAIMS_MANAGER");
                }
                yield new Transition(action, status, stage, ClaimStatus.REWORK_REQUIRED, WorkflowStage.REGISTRATION);
            }
        };
    }

    /** Actions the given roles may take right now. Used to drive buttons in the UI. */
    public Set<ClaimAction> availableActions(State state, Set<ClaimRole> roles) {
        Set<ClaimAction> result = EnumSet.noneOf(ClaimAction.class);
        for (ClaimAction action : ClaimAction.values()) {
            if (action == ClaimAction.SUBMIT) {
                continue;
            }
            WorkflowStage target = action == ClaimAction.RETURN_FOR_REWORK ? WorkflowStage.REGISTRATION : null;
            try {
                apply(state, action, roles, target);
                result.add(action);
            } catch (WorkflowViolationException | StageAccessDeniedException ignored) {
                // not available
            }
        }
        return result;
    }

    /** Stages a claim at {@code stage} may be sent back to. */
    public List<WorkflowStage> reworkTargets(WorkflowStage stage) {
        List<WorkflowStage> targets = new ArrayList<>();
        Arrays.stream(WorkflowStage.values()).filter(s -> s.isBefore(stage)).forEach(targets::add);
        return targets;
    }

    private static void requireActionableAt(State state, ClaimAction action) {
        ClaimStatus status = state.status();
        boolean pendingHere = status.isPending() && status.pendingStage().orElseThrow() == state.stage();
        boolean reworkHere = status == ClaimStatus.REWORK_REQUIRED && state.stage() != WorkflowStage.REGISTRATION;
        if (!pendingHere && !reworkHere) {
            throw violation("ACTION_NOT_ALLOWED_IN_STATUS",
                    action + " is not allowed when the claim is " + status + " at " + state.stage());
        }
    }

    private static void requireOwner(WorkflowStage stage, Set<ClaimRole> roles, ClaimAction action) {
        if (!stage.isOwnedByAnyOf(roles)) {
            throw new StageAccessDeniedException(
                    action + " at " + stage + " requires one of " + stage.ownerRoles() + "; caller has " + roles);
        }
    }

    private static StageAccessDeniedException denied(ClaimAction action, String role) {
        return new StageAccessDeniedException(action + " requires role " + role);
    }

    private static WorkflowViolationException violation(String code, String message) {
        return new WorkflowViolationException(code, message);
    }
}
