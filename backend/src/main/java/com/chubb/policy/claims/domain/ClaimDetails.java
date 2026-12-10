package com.chubb.policy.claims.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Editable claim facts supplied by the initiator at registration and on resubmission. */
public record ClaimDetails(
        String claimantName,
        String claimantEmail,
        LocalDate lossDate,
        String lossCause,
        String lossDescription,
        String lossLocation,
        BigDecimal claimedAmount,
        String currency) {}
