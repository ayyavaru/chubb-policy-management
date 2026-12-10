package com.chubb.policy.application;

import java.math.BigDecimal;
import java.util.Map;

public record PolicySummary(
        long totalPolicies,
        Map<String, Long> countsByStatus,
        Map<String, BigDecimal> premiumByLineOfBusiness,
        long expiringInNext30Days) {}
