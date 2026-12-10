package com.chubb.policy.claims.workflow;

/** Why a claim was declined. Terminal outcome communicated to the policyholder. */
public enum RejectionReason {
    LOSS_NOT_COVERED,
    POLICY_EXCLUSION_APPLIES,
    LATE_NOTIFICATION,
    INSUFFICIENT_EVIDENCE,
    SUSPECTED_FRAUD,
    DUPLICATE_CLAIM,
    OTHER
}
