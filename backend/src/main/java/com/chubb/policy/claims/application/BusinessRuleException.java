package com.chubb.policy.claims.application;

/** A stage-specific business rule failed (e.g. missing mandatory documents). HTTP 422. */
public class BusinessRuleException extends RuntimeException {
    private final String code;

    public BusinessRuleException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
