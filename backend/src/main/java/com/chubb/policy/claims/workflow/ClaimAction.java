package com.chubb.policy.claims.workflow;

/** Commands that move a claim through the workflow. Every executed action is written to the history table. */
public enum ClaimAction {
    /** Initiator registers a new claim (policy validated). */
    SUBMIT,
    /** Stage owner completes their stage (verify, assess, approve, settle) — moves forward one stage. */
    COMPLETE_STAGE,
    /** Stage owner sends the claim back to an earlier stage with a reason. Not terminal. */
    RETURN_FOR_REWORK,
    /** Initiator resubmits after correcting a claim returned to REGISTRATION. */
    RESUBMIT,
    /** Stage owner declines the claim. Terminal unless a manager reopens it. */
    REJECT,
    /** Initiator withdraws the claim at the customer's request (before settlement). */
    WITHDRAW,
    /** Manager reopens a rejected claim on appeal; it goes back to REGISTRATION for new evidence. */
    REOPEN
}
