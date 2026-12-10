package com.chubb.policy.claims.workflow;

/** Thrown when an action is not permitted from the claim's current status/stage. Mapped to HTTP 409. */
public class WorkflowViolationException extends RuntimeException {
    private final String code;

    public WorkflowViolationException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
