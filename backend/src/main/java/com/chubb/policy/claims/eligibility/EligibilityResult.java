package com.chubb.policy.claims.eligibility;

import java.util.List;

public record EligibilityResult(boolean eligible, PolicySnapshot policy, List<EligibilityViolation> violations) {

    public List<EligibilityViolation> errors() {
        return violations.stream().filter(v -> v.severity() == EligibilityViolation.Severity.ERROR).toList();
    }

    public List<EligibilityViolation> warnings() {
        return violations.stream().filter(v -> v.severity() == EligibilityViolation.Severity.WARNING).toList();
    }
}
