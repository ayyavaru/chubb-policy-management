package com.chubb.policy.claims.workflow;

/** Thrown when the actor's roles do not own the stage they are trying to act on. Mapped to HTTP 403. */
public class StageAccessDeniedException extends RuntimeException {
    public StageAccessDeniedException(String message) {
        super(message);
    }
}
