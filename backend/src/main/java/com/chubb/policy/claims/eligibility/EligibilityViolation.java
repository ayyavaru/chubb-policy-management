package com.chubb.policy.claims.eligibility;

/**
 * One finding from policy validation. {@link Severity#ERROR} blocks claim creation;
 * {@link Severity#WARNING} is recorded on the claim and shown to the assessor.
 */
public record EligibilityViolation(String code, Severity severity, String message) {

    public enum Severity { ERROR, WARNING }

    static EligibilityViolation error(String code, String message) {
        return new EligibilityViolation(code, Severity.ERROR, message);
    }

    static EligibilityViolation warning(String code, String message) {
        return new EligibilityViolation(code, Severity.WARNING, message);
    }
}
