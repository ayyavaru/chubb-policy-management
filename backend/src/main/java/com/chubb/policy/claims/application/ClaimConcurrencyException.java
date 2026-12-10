package com.chubb.policy.claims.application;

/** The client acted on a stale version of the claim (someone else changed it first). HTTP 409. */
public class ClaimConcurrencyException extends RuntimeException {
    public ClaimConcurrencyException(String claimNumber, long expected, long actual) {
        super("Claim " + claimNumber + " was modified by another user (expected version " + expected
                + ", current " + actual + "). Reload and retry.");
    }
}
