package com.chubb.policy.infrastructure;

import com.chubb.policy.domain.LineOfBusiness;
import com.chubb.policy.domain.Policy;
import com.chubb.policy.domain.PolicyStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PolicyRepository extends JpaRepository<Policy, UUID>, JpaSpecificationExecutor<Policy> {

    Optional<Policy> findByPolicyNumber(String policyNumber);

    long countByStatus(PolicyStatus status);

    long countByExpiryDateBetween(LocalDate from, LocalDate to);

    @Query("select p.lineOfBusiness as lineOfBusiness, sum(p.premiumAmount) as total from Policy p group by p.lineOfBusiness")
    List<PremiumTotal> premiumTotalsByLineOfBusiness();

    interface PremiumTotal {
        LineOfBusiness getLineOfBusiness();
        BigDecimal getTotal();
    }
}
