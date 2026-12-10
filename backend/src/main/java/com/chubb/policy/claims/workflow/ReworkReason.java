package com.chubb.policy.claims.workflow;

/** Why a claim was sent back. Non-terminal: the claim will come forward again. */
public enum ReworkReason {
    MISSING_DOCUMENTS,
    ILLEGIBLE_DOCUMENTS,
    INCORRECT_CLAIM_DETAILS,
    ASSESSMENT_QUERY,
    AMOUNT_DISCREPANCY,
    INVALID_PAYEE_DETAILS,
    OTHER
}
