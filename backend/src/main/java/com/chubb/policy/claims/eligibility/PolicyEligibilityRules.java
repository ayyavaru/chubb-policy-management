package com.chubb.policy.claims.eligibility;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Policy-number validation and claim eligibility rules applied before a claim may be created.
 *
 * <ol>
 *   <li>Policy number is well formed ({@code POL-YYYY-NNNNNN}) and exists.</li>
 *   <li>Policy is in force: ACTIVE, or EXPIRED with the loss inside the cover period and the claim
 *       reported within the post-expiry reporting window. PENDING and CANCELLED are not claimable.</li>
 *   <li>Loss date is not in the future and lies within effective–expiry dates.</li>
 *   <li>Claim currency matches the policy currency; claimed amount is positive.</li>
 *   <li>No other open claim exists for the same policy and loss date.</li>
 *   <li>Warnings (non-blocking): late notification, policy flagged for review.</li>
 * </ol>
 */
public final class PolicyEligibilityRules {

    public static final Pattern POLICY_NUMBER_FORMAT = Pattern.compile("^POL-\\d{4}-\\d{6}$");

    private final int lateNotificationDays;
    private final int postExpiryReportingDays;

    public PolicyEligibilityRules(int lateNotificationDays, int postExpiryReportingDays) {
        this.lateNotificationDays = lateNotificationDays;
        this.postExpiryReportingDays = postExpiryReportingDays;
    }

    public static String normalise(String policyNumber) {
        return policyNumber == null ? null : policyNumber.trim().toUpperCase(Locale.ROOT);
    }

    public static boolean isWellFormed(String policyNumber) {
        return policyNumber != null && POLICY_NUMBER_FORMAT.matcher(normalise(policyNumber)).matches();
    }

    /**
     * @param policy             the policy found for the number, or empty if none exists
     * @param lossDate           date of loss (required)
     * @param claimedAmount      optional at pre-validation time, required at creation
     * @param claimCurrency      optional at pre-validation time, required at creation
     * @param openDuplicateClaim claim number of an existing open claim for the same policy and loss date
     * @param today              the business date (injected for testability)
     */
    public EligibilityResult evaluate(String policyNumber,
                                      Optional<PolicySnapshot> policy,
                                      LocalDate lossDate,
                                      BigDecimal claimedAmount,
                                      String claimCurrency,
                                      Optional<String> openDuplicateClaim,
                                      LocalDate today) {
        List<EligibilityViolation> violations = new ArrayList<>();

        if (!isWellFormed(policyNumber)) {
            violations.add(EligibilityViolation.error("INVALID_POLICY_NUMBER_FORMAT",
                    "Policy number must match POL-YYYY-NNNNNN, e.g. POL-2026-000123"));
            return new EligibilityResult(false, null, violations);
        }
        if (policy.isEmpty()) {
            violations.add(EligibilityViolation.error("POLICY_NOT_FOUND",
                    "No policy exists with number " + normalise(policyNumber)));
            return new EligibilityResult(false, null, violations);
        }

        PolicySnapshot p = policy.get();
        checkPolicyStatus(p, lossDate, today, violations);
        checkLossDate(p, lossDate, today, violations);
        checkAmount(p, claimedAmount, claimCurrency, violations);

        openDuplicateClaim.ifPresent(existing -> violations.add(EligibilityViolation.error("DUPLICATE_OPEN_CLAIM",
                "Claim " + existing + " is already open for this policy and loss date; update that claim instead")));

        if (p.flaggedForReview()) {
            violations.add(EligibilityViolation.warning("POLICY_UNDER_REVIEW",
                    "Policy is flagged for underwriting review; the assessor will be alerted"));
        }

        boolean eligible = violations.stream().noneMatch(v -> v.severity() == EligibilityViolation.Severity.ERROR);
        return new EligibilityResult(eligible, p, List.copyOf(violations));
    }

    private void checkPolicyStatus(PolicySnapshot p, LocalDate lossDate, LocalDate today, List<EligibilityViolation> out) {
        switch (p.status()) {
            case "ACTIVE" -> { /* in force */ }
            case "EXPIRED" -> {
                LocalDate reportingDeadline = p.expiryDate().plusDays(postExpiryReportingDays);
                if (today.isAfter(reportingDeadline)) {
                    out.add(EligibilityViolation.error("POLICY_EXPIRED_REPORTING_WINDOW_CLOSED",
                            "Policy expired on " + p.expiryDate() + "; losses had to be reported by " + reportingDeadline));
                } else if (lossDate != null && !lossDate.isAfter(p.expiryDate())) {
                    out.add(EligibilityViolation.warning("POLICY_EXPIRED_LOSS_IN_PERIOD",
                            "Policy has expired but the loss date falls within the cover period"));
                }
            }
            case "PENDING" -> out.add(EligibilityViolation.error("POLICY_NOT_IN_FORCE",
                    "Policy is pending and not yet in force"));
            case "CANCELLED" -> out.add(EligibilityViolation.error("POLICY_CANCELLED",
                    "Policy has been cancelled; claims cannot be registered"));
            default -> out.add(EligibilityViolation.error("POLICY_STATUS_UNKNOWN",
                    "Policy status " + p.status() + " is not claimable"));
        }
    }

    private void checkLossDate(PolicySnapshot p, LocalDate lossDate, LocalDate today, List<EligibilityViolation> out) {
        if (lossDate == null) {
            out.add(EligibilityViolation.error("LOSS_DATE_REQUIRED", "Date of loss is required"));
            return;
        }
        if (lossDate.isAfter(today)) {
            out.add(EligibilityViolation.error("LOSS_DATE_IN_FUTURE", "Date of loss cannot be in the future"));
            return;
        }
        if (lossDate.isBefore(p.effectiveDate()) || lossDate.isAfter(p.expiryDate())) {
            out.add(EligibilityViolation.error("LOSS_OUTSIDE_COVERAGE_PERIOD",
                    "Loss date " + lossDate + " is outside the cover period " + p.effectiveDate() + " to " + p.expiryDate()));
        }
        long daysSinceLoss = ChronoUnit.DAYS.between(lossDate, today);
        if (daysSinceLoss > lateNotificationDays) {
            out.add(EligibilityViolation.warning("LATE_NOTIFICATION",
                    "Loss reported " + daysSinceLoss + " days after it occurred (threshold " + lateNotificationDays + ")"));
        }
    }

    private void checkAmount(PolicySnapshot p, BigDecimal amount, String currency, List<EligibilityViolation> out) {
        if (amount != null && amount.signum() <= 0) {
            out.add(EligibilityViolation.error("INVALID_CLAIMED_AMOUNT", "Claimed amount must be greater than zero"));
        }
        if (currency != null && !currency.equalsIgnoreCase(p.currency())) {
            out.add(EligibilityViolation.error("CURRENCY_MISMATCH",
                    "Claim currency " + currency + " does not match policy currency " + p.currency()));
        }
    }
}
