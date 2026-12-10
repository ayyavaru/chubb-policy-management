package com.chubb.policy.claims;

import com.chubb.policy.claims.eligibility.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PolicyEligibilityRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    private final PolicyEligibilityRules rules = new PolicyEligibilityRules(30, 90);

    private static PolicySnapshot policy(String status, LocalDate from, LocalDate to, boolean flagged) {
        return new PolicySnapshot(UUID.randomUUID(), "POL-2026-000001", "Aster Holdings", "PROPERTY",
                status, "SGD", from, to, flagged);
    }

    private EligibilityResult evaluate(PolicySnapshot p, LocalDate lossDate, String currency) {
        return rules.evaluate("POL-2026-000001", Optional.ofNullable(p), lossDate, new BigDecimal("1000"),
                currency, Optional.empty(), TODAY);
    }

    private static List<String> codes(EligibilityResult r) {
        return r.violations().stream().map(EligibilityViolation::code).toList();
    }

    @Test
    void activePolicyWithLossInPeriodIsEligible() {
        EligibilityResult r = evaluate(policy("ACTIVE", TODAY.minusYears(1), TODAY.plusYears(1), false),
                TODAY.minusDays(3), "SGD");
        assertTrue(r.eligible());
        assertTrue(r.violations().isEmpty());
    }

    @Test
    void malformedPolicyNumberIsRejectedBeforeLookup() {
        EligibilityResult r = rules.evaluate("12345", Optional.empty(), TODAY, null, null, Optional.empty(), TODAY);
        assertFalse(r.eligible());
        assertEquals(List.of("INVALID_POLICY_NUMBER_FORMAT"), codes(r));
    }

    @Test
    void unknownPolicyIsNotFound() {
        assertEquals(List.of("POLICY_NOT_FOUND"), codes(evaluate(null, TODAY, "SGD")));
    }

    @Test
    void cancelledAndPendingPoliciesAreNotClaimable() {
        assertTrue(codes(evaluate(policy("CANCELLED", TODAY.minusYears(1), TODAY.plusYears(1), false),
                TODAY.minusDays(1), "SGD")).contains("POLICY_CANCELLED"));
        assertTrue(codes(evaluate(policy("PENDING", TODAY.minusYears(1), TODAY.plusYears(1), false),
                TODAY.minusDays(1), "SGD")).contains("POLICY_NOT_IN_FORCE"));
    }

    @Test
    void expiredPolicyClaimableWithinReportingWindowOnly() {
        EligibilityResult recent = evaluate(policy("EXPIRED", TODAY.minusYears(1), TODAY.minusDays(10), false),
                TODAY.minusDays(20), "SGD");
        assertTrue(recent.eligible());
        assertTrue(codes(recent).contains("POLICY_EXPIRED_LOSS_IN_PERIOD"));

        EligibilityResult stale = evaluate(policy("EXPIRED", TODAY.minusYears(2), TODAY.minusDays(200), false),
                TODAY.minusDays(250), "SGD");
        assertFalse(stale.eligible());
        assertTrue(codes(stale).contains("POLICY_EXPIRED_REPORTING_WINDOW_CLOSED"));
    }

    @Test
    void lossDateMustBeInCoverAndNotInFuture() {
        PolicySnapshot p = policy("ACTIVE", TODAY.minusMonths(1), TODAY.plusYears(1), false);
        assertTrue(codes(evaluate(p, TODAY.plusDays(1), "SGD")).contains("LOSS_DATE_IN_FUTURE"));
        assertTrue(codes(evaluate(p, TODAY.minusMonths(2), "SGD")).contains("LOSS_OUTSIDE_COVERAGE_PERIOD"));
    }

    @Test
    void currencyMismatchAndDuplicateBlock() {
        PolicySnapshot p = policy("ACTIVE", TODAY.minusYears(1), TODAY.plusYears(1), false);
        assertTrue(codes(evaluate(p, TODAY.minusDays(1), "USD")).contains("CURRENCY_MISMATCH"));

        EligibilityResult dup = rules.evaluate("pol-2026-000001 ", Optional.of(p), TODAY.minusDays(1),
                BigDecimal.TEN, "SGD", Optional.of("CLM-2026-000007"), TODAY);
        assertFalse(dup.eligible());
        assertTrue(codes(dup).contains("DUPLICATE_OPEN_CLAIM"));
    }

    @Test
    void lateNotificationAndFlaggedPolicyAreWarningsOnly() {
        EligibilityResult r = evaluate(policy("ACTIVE", TODAY.minusYears(1), TODAY.plusYears(1), true),
                TODAY.minusDays(45), "SGD");
        assertTrue(r.eligible());
        assertEquals(List.of("LATE_NOTIFICATION", "POLICY_UNDER_REVIEW"), codes(r));
    }
}
