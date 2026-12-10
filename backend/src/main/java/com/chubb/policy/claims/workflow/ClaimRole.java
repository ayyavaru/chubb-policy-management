package com.chubb.policy.claims.workflow;

/**
 * Business roles that participate in the claims workflow.
 *
 * <p>In production these are mapped from identity-provider groups (JWT claims). Locally they are
 * supplied through the {@code X-User-Roles} header — see {@code ActorArgumentResolver}.
 */
public enum ClaimRole {
    /** Customer service / broker desk. Registers claims, corrects them and resubmits after rework. */
    CLAIM_INITIATOR,
    /** Operations team. Checks that every mandatory document for the line of business is present and legible. */
    DOCUMENT_VERIFIER,
    /** Claims adjuster. Confirms coverage, investigates the loss and fixes the assessed amount. */
    CLAIMS_ASSESSOR,
    /** Approves claims up to the configured authority limit. */
    CLAIMS_APPROVER,
    /** Approves above the authority limit and may reopen rejected claims (appeal). */
    CLAIMS_MANAGER,
    /** Finance. Releases payment and records the settlement reference. */
    FINANCE_OFFICER
}
