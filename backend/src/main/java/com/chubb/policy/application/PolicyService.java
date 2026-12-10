package com.chubb.policy.application;

import com.chubb.policy.domain.LineOfBusiness;
import com.chubb.policy.domain.Policy;
import com.chubb.policy.domain.PolicyStatus;
import com.chubb.policy.infrastructure.PolicyRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class PolicyService {

    static final int MAX_FLAG_BATCH = 100;

    private final PolicyRepository repository;

    public PolicyService(PolicyRepository repository) {
        this.repository = repository;
    }

    public Page<Policy> search(String q, PolicyStatus status, LineOfBusiness lob, String region, Boolean flagged,
                               Pageable pageable) {
        return repository.findAll(PolicySpecifications.filters(q, status, lob, region, flagged), pageable);
    }

    @Cacheable(value = "policyById", key = "#id")
    public Policy get(UUID id) {
        return repository.findById(id).orElseThrow(() -> new PolicyNotFoundException(id));
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "policyById", allEntries = true),
            @CacheEvict(value = "policySummary", allEntries = true)})
    public int flag(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("At least one policy ID is required");
        }
        if (ids.size() > MAX_FLAG_BATCH) {
            throw new IllegalArgumentException("A maximum of " + MAX_FLAG_BATCH + " policies can be flagged per request");
        }
        Set<UUID> unique = new HashSet<>(ids);
        List<Policy> found = repository.findAllById(unique);
        if (found.size() != unique.size()) {
            throw new PolicyNotFoundException("one or more of the requested IDs");
        }
        found.forEach(Policy::flagForReview);
        return found.size();
    }

    @Cacheable("policySummary")
    public PolicySummary summary() {
        Map<String, Long> statusCounts = new LinkedHashMap<>();
        for (PolicyStatus s : PolicyStatus.values()) {
            statusCounts.put(s.name(), repository.countByStatus(s));
        }
        Map<String, BigDecimal> premiumByLine = new LinkedHashMap<>();
        repository.premiumTotalsByLineOfBusiness()
                .forEach(row -> premiumByLine.put(row.getLineOfBusiness().name(), row.getTotal()));
        LocalDate today = LocalDate.now();
        return new PolicySummary(repository.count(), statusCounts, premiumByLine,
                repository.countByExpiryDateBetween(today, today.plusDays(30)));
    }
}
