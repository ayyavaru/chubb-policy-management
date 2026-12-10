package com.chubb.policy.claims.api;

import com.chubb.policy.claims.api.ClaimDtos.*;
import com.chubb.policy.claims.application.Actor;
import com.chubb.policy.claims.application.ClaimCommands;
import com.chubb.policy.claims.application.ClaimQueryService;
import com.chubb.policy.claims.application.ClaimService;
import com.chubb.policy.claims.application.ClaimsProperties;
import com.chubb.policy.claims.domain.Claim;
import com.chubb.policy.claims.workflow.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Claims workflow API. Each stage has its own endpoint so request bodies stay specific and the
 * contract documents the process; all of them route through the same state machine.
 *
 * <pre>
 * POST /claims/eligibility                       validate policy number + loss date (no side effects)
 * POST /claims                                   register (CLAIM_INITIATOR)        → PENDING_DOCUMENT_VERIFICATION
 * POST /claims/{id}/document-verification        DOCUMENT_VERIFIER                 → PENDING_ASSESSMENT
 * POST /claims/{id}/assessment                   CLAIMS_ASSESSOR                   → PENDING_APPROVAL
 * POST /claims/{id}/approval                     CLAIMS_APPROVER / CLAIMS_MANAGER  → PENDING_SETTLEMENT
 * POST /claims/{id}/settlement                   FINANCE_OFFICER                   → SETTLED
 * POST /claims/{id}/rework                       current stage owner               → REWORK_REQUIRED @ earlier stage
 * POST /claims/{id}/rejection                    current stage owner               → REJECTED
 * POST /claims/{id}/resubmission                 CLAIM_INITIATOR                   → PENDING_DOCUMENT_VERIFICATION
 * POST /claims/{id}/withdrawal                   CLAIM_INITIATOR                   → WITHDRAWN
 * POST /claims/{id}/reopen                       CLAIMS_MANAGER                    → REWORK_REQUIRED @ REGISTRATION
 * </pre>
 */
@RestController
@RequestMapping("/api/v1/claims")
@Tag(name = "Claims", description = "Claim registration and sequential workflow")
public class ClaimController {

    private static final Set<String> SORTABLE = Set.of("claimNumber", "createdAt", "updatedAt", "lossDate", "claimedAmount", "status");

    private final ClaimService commands;
    private final ClaimQueryService queries;
    private final ClaimsProperties properties;

    public ClaimController(ClaimService commands, ClaimQueryService queries, ClaimsProperties properties) {
        this.commands = commands;
        this.queries = queries;
        this.properties = properties;
    }

    // ------------------------------------------------------------------ reference data

    @GetMapping("/workflow")
    @Operation(summary = "Stages, owner roles, statuses and reason codes (drives the UI)")
    public WorkflowDefinition workflow() {
        Map<WorkflowStage, String> endpoints = Map.of(
                WorkflowStage.REGISTRATION, "POST /api/v1/claims | /{id}/resubmission",
                WorkflowStage.DOCUMENT_VERIFICATION, "POST /api/v1/claims/{id}/document-verification",
                WorkflowStage.ASSESSMENT, "POST /api/v1/claims/{id}/assessment",
                WorkflowStage.APPROVAL, "POST /api/v1/claims/{id}/approval",
                WorkflowStage.SETTLEMENT, "POST /api/v1/claims/{id}/settlement");
        List<StageDefinition> stages = Arrays.stream(WorkflowStage.values())
                .map(s -> new StageDefinition(s, s.order(), s.displayName(), s.ownerRoles(), endpoints.get(s))).toList();
        return new WorkflowDefinition(stages, List.of(ClaimStatus.values()), List.of(ReworkReason.values()),
                List.of(RejectionReason.values()), List.of(DocumentType.values()),
                properties.workflow().maxReworkCycles(), properties.workflow().approvalAuthorityLimit());
    }

    // ------------------------------------------------------------------ creation

    @PostMapping("/eligibility")
    @Operation(summary = "Validate a policy number and loss date before registering a claim")
    public EligibilityResponse eligibility(@Valid @RequestBody EligibilityRequest request) {
        return EligibilityResponse.from(commands.checkEligibility(request.policyNumber(), request.lossDate(),
                request.claimedAmount(), request.currency()));
    }

    @PostMapping
    @Operation(summary = "Register a claim. Send Idempotency-Key to make retries safe.")
    public ResponseEntity<ClaimResponse> create(
            @Valid @RequestBody CreateClaimRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @CurrentActor Actor actor) {
        if (idempotencyKey != null && (idempotencyKey.isBlank() || idempotencyKey.length() > 80)) {
            throw new IllegalArgumentException("Idempotency-Key must be 1-80 characters");
        }
        Claim claim = commands.create(request.toCommand(), actor, idempotencyKey);
        var location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(claim.getId()).toUri();
        return ResponseEntity.created(location).body(view(claim.getId(), actor));
    }

    // ------------------------------------------------------------------ queries

    @GetMapping
    @Operation(summary = "Search claims; myQueue=true returns claims waiting at stages the caller owns")
    public Page<ClaimSummaryResponse> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) ClaimStatus status,
            @RequestParam(required = false) WorkflowStage stage,
            @RequestParam(defaultValue = "false") boolean myQueue,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "updatedAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDirection,
            @CurrentActor Actor actor) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page must be >= 0 and size must be between 1 and 100");
        }
        if (!SORTABLE.contains(sortBy)) {
            throw new IllegalArgumentException("Unsupported sortBy field: " + sortBy + ". Allowed: " + SORTABLE);
        }
        Sort sort = Sort.by("asc".equalsIgnoreCase(sortDirection) ? Sort.Direction.ASC : Sort.Direction.DESC, sortBy);
        return queries.search(new ClaimQueryService.SearchCriteria(search, status, stage, myQueue), actor,
                PageRequest.of(page, size, sort)).map(ClaimSummaryResponse::from);
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        return queries.summary();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Claim detail including the actions available to the caller")
    public ClaimResponse get(@PathVariable UUID id, @CurrentActor Actor actor) {
        return view(id, actor);
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "Audit trail of every workflow action, oldest first")
    public List<HistoryResponse> history(@PathVariable UUID id) {
        return queries.history(id).stream().map(HistoryResponse::from).toList();
    }

    // ------------------------------------------------------------------ sequential stages

    @PostMapping("/{id}/document-verification")
    public ClaimResponse verifyDocuments(@PathVariable UUID id, @Valid @RequestBody VerifyDocumentsRequest r,
                                         @CurrentActor Actor actor) {
        commands.verifyDocuments(id, new ClaimCommands.VerifyDocuments(r.expectedVersion(), r.comment()), actor);
        return view(id, actor);
    }

    @PostMapping("/{id}/assessment")
    public ClaimResponse assess(@PathVariable UUID id, @Valid @RequestBody AssessmentRequest r, @CurrentActor Actor actor) {
        commands.assess(id, new ClaimCommands.Assess(r.expectedVersion(), r.assessedAmount(), r.coverageConfirmed(),
                r.comment()), actor);
        return view(id, actor);
    }

    @PostMapping("/{id}/approval")
    public ClaimResponse approve(@PathVariable UUID id, @Valid @RequestBody ApprovalRequest r, @CurrentActor Actor actor) {
        commands.approve(id, new ClaimCommands.Approve(r.expectedVersion(), r.approvedAmount(), r.comment()), actor);
        return view(id, actor);
    }

    @PostMapping("/{id}/settlement")
    public ClaimResponse settle(@PathVariable UUID id, @Valid @RequestBody SettlementRequest r, @CurrentActor Actor actor) {
        commands.settle(id, new ClaimCommands.Settle(r.expectedVersion(), r.settledAmount(), r.paymentReference(),
                r.paymentDate(), r.comment()), actor);
        return view(id, actor);
    }

    // ------------------------------------------------------------------ rejection / rework / resubmission

    @PostMapping("/{id}/rework")
    public ClaimResponse rework(@PathVariable UUID id, @Valid @RequestBody ReworkRequest r, @CurrentActor Actor actor) {
        commands.returnForRework(id, new ClaimCommands.ReturnForRework(r.expectedVersion(), r.targetStage(),
                r.reason(), r.comment()), actor);
        return view(id, actor);
    }

    @PostMapping("/{id}/rejection")
    public ClaimResponse reject(@PathVariable UUID id, @Valid @RequestBody RejectionRequest r, @CurrentActor Actor actor) {
        commands.reject(id, new ClaimCommands.Reject(r.expectedVersion(), r.reason(), r.comment()), actor);
        return view(id, actor);
    }

    @PostMapping("/{id}/resubmission")
    public ClaimResponse resubmit(@PathVariable UUID id, @Valid @RequestBody ResubmissionRequest r,
                                  @CurrentActor Actor actor) {
        commands.resubmit(id, r.toCommand(), actor);
        return view(id, actor);
    }

    @PostMapping("/{id}/withdrawal")
    public ClaimResponse withdraw(@PathVariable UUID id, @Valid @RequestBody CommentRequest r, @CurrentActor Actor actor) {
        commands.withdraw(id, new ClaimCommands.Withdraw(r.expectedVersion(), r.comment()), actor);
        return view(id, actor);
    }

    @PostMapping("/{id}/reopen")
    public ClaimResponse reopen(@PathVariable UUID id, @Valid @RequestBody CommentRequest r, @CurrentActor Actor actor) {
        commands.reopen(id, new ClaimCommands.Reopen(r.expectedVersion(), r.comment()), actor);
        return view(id, actor);
    }

    private ClaimResponse view(UUID id, Actor actor) {
        return ClaimResponse.from(queries.get(id, actor));
    }
}
