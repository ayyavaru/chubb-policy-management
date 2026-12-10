package com.chubb.policy.claims.application;

import com.chubb.policy.claims.eligibility.EligibilityViolation;

import java.util.List;

/** Claim creation refused by policy validation. HTTP 422 with the list of violations. */
public class PolicyNotEligibleException extends RuntimeException {
    private final List<EligibilityViolation> violations;

    public PolicyNotEligibleException(List<EligibilityViolation> violations) {
        super("Policy is not eligible for a claim: " + violations.stream().map(EligibilityViolation::code).toList());
        this.violations = List.copyOf(violations);
    }

    public List<EligibilityViolation> violations() {
        return violations;
    }
}
