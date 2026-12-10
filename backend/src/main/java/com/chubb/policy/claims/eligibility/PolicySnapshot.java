package com.chubb.policy.claims.eligibility;

import java.time.LocalDate;
import java.util.UUID;

/** Read-only view of the policy fields that claim eligibility depends on. */
public record PolicySnapshot(
        UUID policyId,
        String policyNumber,
        String policyholderName,
        String lineOfBusiness,
        String status,
        String currency,
        LocalDate effectiveDate,
        LocalDate expiryDate,
        boolean flaggedForReview) {}
