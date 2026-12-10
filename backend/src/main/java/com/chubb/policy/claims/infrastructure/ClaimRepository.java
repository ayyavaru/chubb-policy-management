package com.chubb.policy.claims.infrastructure;

import com.chubb.policy.claims.domain.Claim;
import com.chubb.policy.claims.workflow.ClaimStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClaimRepository extends JpaRepository<Claim, UUID>, JpaSpecificationExecutor<Claim> {

    @EntityGraph(attributePaths = "documents")
    @Query("select c from Claim c where c.id = :id")
    Optional<Claim> findWithDocumentsById(UUID id);

    Optional<Claim> findByIdempotencyKey(String idempotencyKey);

    Optional<Claim> findFirstByPolicyIdAndLossDateAndStatusNotIn(UUID policyId, LocalDate lossDate,
                                                                 Collection<ClaimStatus> excluded);

    @Query("select c.status, count(c) from Claim c group by c.status")
    List<Object[]> countByStatus();

    @Query("select c.currentStage, count(c) from Claim c where c.status = com.chubb.policy.claims.workflow.ClaimStatus.REWORK_REQUIRED group by c.currentStage")
    List<Object[]> countReworkByStage();
}
