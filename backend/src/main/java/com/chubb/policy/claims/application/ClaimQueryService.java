package com.chubb.policy.claims.application;

import com.chubb.policy.claims.domain.Claim;
import com.chubb.policy.claims.domain.ClaimDocument;
import com.chubb.policy.claims.domain.ClaimStatusHistory;
import com.chubb.policy.claims.infrastructure.ClaimRepository;
import com.chubb.policy.claims.infrastructure.ClaimStatusHistoryRepository;
import com.chubb.policy.claims.workflow.*;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Read side: search, role work queues, claim detail with the actions the caller may take. */
@Service
@Transactional(readOnly = true)
public class ClaimQueryService {

    private final ClaimRepository claims;
    private final ClaimStatusHistoryRepository history;
    private final ClaimStateMachine stateMachine;

    public ClaimQueryService(ClaimRepository claims, ClaimStatusHistoryRepository history, ClaimStateMachine stateMachine) {
        this.claims = claims;
        this.history = history;
        this.stateMachine = stateMachine;
    }

    public record SearchCriteria(String search, ClaimStatus status, WorkflowStage stage, boolean myQueue) {}

    /** Detail view enriched with what the caller can do next. */
    public record ClaimView(Claim claim, Set<ClaimAction> availableActions, List<WorkflowStage> reworkTargets,
                            Set<DocumentType> missingDocuments, int maxReworkCycles) {}

    public Page<Claim> search(SearchCriteria criteria, Actor actor, Pageable pageable) {
        return claims.findAll(specification(criteria, actor), pageable);
    }

    public ClaimView get(UUID id, Actor actor) {
        Claim claim = claims.findWithDocumentsById(id).orElseThrow(() -> new ClaimNotFoundException(id));
        var state = new ClaimStateMachine.State(claim.getStatus(), claim.getCurrentStage(), claim.getReworkCount());
        Set<ClaimAction> actions = stateMachine.availableActions(state, actor.roles());
        List<WorkflowStage> targets = actions.contains(ClaimAction.RETURN_FOR_REWORK)
                ? stateMachine.reworkTargets(claim.getCurrentStage()) : List.of();
        Set<DocumentType> missing = DocumentRequirements.missing(claim.getLineOfBusiness(),
                claim.getDocuments().stream().map(ClaimDocument::getDocumentType).toList());
        return new ClaimView(claim, actions, targets, missing, stateMachine.maxReworkCycles());
    }

    public List<ClaimStatusHistory> history(UUID id) {
        if (!claims.existsById(id)) {
            throw new ClaimNotFoundException(id);
        }
        return history.findByClaimIdOrderBySequenceNoAsc(id);
    }

    public Map<String, Object> summary() {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        Arrays.stream(ClaimStatus.values()).forEach(s -> byStatus.put(s.name(), 0L));
        claims.countByStatus().forEach(row -> byStatus.put(((ClaimStatus) row[0]).name(), (Long) row[1]));
        Map<String, Long> reworkByStage = new LinkedHashMap<>();
        claims.countReworkByStage().forEach(row -> reworkByStage.put(((WorkflowStage) row[0]).name(), (Long) row[1]));
        long open = byStatus.entrySet().stream()
                .filter(e -> !ClaimStatus.valueOf(e.getKey()).isTerminal()).mapToLong(Map.Entry::getValue).sum();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalClaims", byStatus.values().stream().mapToLong(Long::longValue).sum());
        result.put("openClaims", open);
        result.put("countsByStatus", byStatus);
        result.put("reworkByStage", reworkByStage);
        return result;
    }

    private static Specification<Claim> specification(SearchCriteria c, Actor actor) {
        return (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (c.search() != null && !c.search().isBlank()) {
                String q = "%" + c.search().trim().toLowerCase(Locale.ROOT) + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("claimNumber")), q),
                        cb.like(cb.lower(root.get("policyNumber")), q),
                        cb.like(cb.lower(root.get("claimantName")), q)));
            }
            if (c.status() != null) {
                p.add(cb.equal(root.get("status"), c.status()));
            }
            if (c.stage() != null) {
                p.add(cb.equal(root.get("currentStage"), c.stage()));
            }
            if (c.myQueue()) {
                // Claims waiting at a stage the caller owns (pending there, or returned there for rework).
                List<WorkflowStage> owned = Arrays.stream(WorkflowStage.values())
                        .filter(s -> s.isOwnedByAnyOf(actor.roles())).toList();
                if (owned.isEmpty()) {
                    p.add(cb.disjunction());
                } else {
                    List<ClaimStatus> active = Arrays.stream(ClaimStatus.values())
                            .filter(s -> s.isPending() || s == ClaimStatus.REWORK_REQUIRED).toList();
                    p.add(root.get("currentStage").in(owned));
                    p.add(root.get("status").in(active));
                }
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
    }
}
