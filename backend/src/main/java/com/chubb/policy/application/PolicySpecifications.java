package com.chubb.policy.application;

import com.chubb.policy.domain.LineOfBusiness;
import com.chubb.policy.domain.Policy;
import com.chubb.policy.domain.PolicyStatus;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class PolicySpecifications {

    private PolicySpecifications() {}

    public static Specification<Policy> filters(String search, PolicyStatus status, LineOfBusiness lob,
                                                String region, Boolean flagged) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (search != null && !search.isBlank()) {
                String q = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("policyNumber")), q),
                        cb.like(cb.lower(root.get("policyholderName")), q),
                        cb.like(cb.lower(root.get("underwriter")), q)));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (lob != null) {
                predicates.add(cb.equal(root.get("lineOfBusiness"), lob));
            }
            if (region != null && !region.isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("region")), region.trim().toLowerCase(Locale.ROOT)));
            }
            if (flagged != null) {
                predicates.add(cb.equal(root.get("flaggedForReview"), flagged));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
