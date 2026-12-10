package com.chubb.policy.claims.workflow;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * The sequential stages a claim passes through. A claim is always "at" exactly one stage; the stage
 * owner(s) are the only roles that can act on it there.
 *
 * <pre>
 * REGISTRATION → DOCUMENT_VERIFICATION → ASSESSMENT → APPROVAL → SETTLEMENT → (SETTLED)
 * </pre>
 */
public enum WorkflowStage {
    REGISTRATION(1, "Claim registration", EnumSet.of(ClaimRole.CLAIM_INITIATOR)),
    DOCUMENT_VERIFICATION(2, "Document verification", EnumSet.of(ClaimRole.DOCUMENT_VERIFIER)),
    ASSESSMENT(3, "Loss assessment", EnumSet.of(ClaimRole.CLAIMS_ASSESSOR)),
    APPROVAL(4, "Approval", EnumSet.of(ClaimRole.CLAIMS_APPROVER, ClaimRole.CLAIMS_MANAGER)),
    SETTLEMENT(5, "Settlement and payment", EnumSet.of(ClaimRole.FINANCE_OFFICER));

    private final int order;
    private final String displayName;
    private final Set<ClaimRole> ownerRoles;

    WorkflowStage(int order, String displayName, Set<ClaimRole> ownerRoles) {
        this.order = order;
        this.displayName = displayName;
        this.ownerRoles = ownerRoles;
    }

    public int order() {
        return order;
    }

    public String displayName() {
        return displayName;
    }

    public Set<ClaimRole> ownerRoles() {
        return EnumSet.copyOf(ownerRoles);
    }

    public boolean isOwnedByAnyOf(Set<ClaimRole> roles) {
        return roles.stream().anyMatch(ownerRoles::contains);
    }

    public boolean isBefore(WorkflowStage other) {
        return order < other.order;
    }

    /** The next stage in sequence, or empty for {@link #SETTLEMENT}. */
    public Optional<WorkflowStage> next() {
        return Arrays.stream(values()).filter(s -> s.order == order + 1).findFirst();
    }
}
