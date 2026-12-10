package com.chubb.policy.claims.events;

import com.chubb.policy.claims.workflow.ClaimStatus;
import com.chubb.policy.claims.workflow.Transition;

/** Lifecycle event names published on {@code chubb.claims.lifecycle.v1}. */
public enum ClaimEventType {
    CLAIM_SUBMITTED,
    CLAIM_DOCUMENTS_VERIFIED,
    CLAIM_ASSESSED,
    CLAIM_APPROVED,
    CLAIM_SETTLED,
    CLAIM_RETURNED_FOR_REWORK,
    CLAIM_REWORK_COMPLETED,
    CLAIM_RESUBMITTED,
    CLAIM_REJECTED,
    CLAIM_WITHDRAWN,
    CLAIM_REOPENED;

    public static ClaimEventType of(Transition t) {
        return switch (t.action()) {
            case SUBMIT -> CLAIM_SUBMITTED;
            case RETURN_FOR_REWORK -> CLAIM_RETURNED_FOR_REWORK;
            case RESUBMIT -> CLAIM_RESUBMITTED;
            case REJECT -> CLAIM_REJECTED;
            case WITHDRAW -> CLAIM_WITHDRAWN;
            case REOPEN -> CLAIM_REOPENED;
            case COMPLETE_STAGE -> {
                if (t.fromStatus() == ClaimStatus.REWORK_REQUIRED) {
                    yield CLAIM_REWORK_COMPLETED;
                }
                yield switch (t.fromStage()) {
                    case DOCUMENT_VERIFICATION -> CLAIM_DOCUMENTS_VERIFIED;
                    case ASSESSMENT -> CLAIM_ASSESSED;
                    case APPROVAL -> CLAIM_APPROVED;
                    case SETTLEMENT -> CLAIM_SETTLED;
                    case REGISTRATION -> CLAIM_RESUBMITTED;
                };
            }
        };
    }
}
