package com.chubb.policy.claims.application;

public class ClaimNotFoundException extends RuntimeException {
    public ClaimNotFoundException(Object id) {
        super("Claim not found: " + id);
    }
}
