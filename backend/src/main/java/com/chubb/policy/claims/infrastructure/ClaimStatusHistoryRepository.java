package com.chubb.policy.claims.infrastructure;

import com.chubb.policy.claims.domain.ClaimStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface ClaimStatusHistoryRepository extends JpaRepository<ClaimStatusHistory, UUID> {

    List<ClaimStatusHistory> findByClaimIdOrderBySequenceNoAsc(UUID claimId);

    @Query("select coalesce(max(h.sequenceNo), 0) from ClaimStatusHistory h where h.claimId = :claimId")
    int maxSequenceNo(UUID claimId);
}
