package com.chubb.policy.claims.application;

import com.chubb.policy.claims.application.ClaimCommands.*;
import com.chubb.policy.claims.domain.Claim;
import com.chubb.policy.claims.domain.ClaimDocument;
import com.chubb.policy.claims.domain.ClaimStatusHistory;
import com.chubb.policy.claims.eligibility.EligibilityResult;
import com.chubb.policy.claims.eligibility.EligibilityViolation;
import com.chubb.policy.claims.eligibility.PolicyEligibilityRules;
import com.chubb.policy.claims.eligibility.PolicySnapshot;
import com.chubb.policy.claims.events.ClaimEventWriter;
import com.chubb.policy.claims.infrastructure.ClaimNumberGenerator;
import com.chubb.policy.claims.infrastructure.ClaimRepository;
import com.chubb.policy.claims.infrastructure.ClaimStatusHistoryRepository;
import com.chubb.policy.claims.workflow.*;
import com.chubb.policy.infrastructure.PolicyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Command side of the claims workflow. Every public method is one transaction that
 * <ol>
 *   <li>loads the claim and checks the client's expected version (optimistic locking);</li>
 *   <li>asks {@link ClaimStateMachine} whether the action is legal for this status, stage and role;</li>
 *   <li>applies the stage's business rules (documents, amounts, authority, four-eyes);</li>
 *   <li>updates the claim, appends a history row and writes outbox events — atomically.</li>
 * </ol>
 */
@Service
@Transactional
public class ClaimService {

    private static final Logger log = LoggerFactory.getLogger(ClaimService.class);
    private static final Set<ClaimStatus> CLOSED = EnumSet.of(ClaimStatus.SETTLED, ClaimStatus.REJECTED, ClaimStatus.WITHDRAWN);

    private final ClaimRepository claims;
    private final ClaimStatusHistoryRepository history;
    private final PolicyRepository policies;
    private final ClaimStateMachine stateMachine;
    private final PolicyEligibilityRules eligibilityRules;
    private final ClaimEventWriter events;
    private final ClaimNumberGenerator claimNumbers;
    private final ClaimsProperties properties;
    private final Clock clock;

    public ClaimService(ClaimRepository claims, ClaimStatusHistoryRepository history, PolicyRepository policies,
                        ClaimStateMachine stateMachine, PolicyEligibilityRules eligibilityRules,
                        ClaimEventWriter events, ClaimNumberGenerator claimNumbers,
                        ClaimsProperties properties, Clock clock) {
        this.claims = claims;
        this.history = history;
        this.policies = policies;
        this.stateMachine = stateMachine;
        this.eligibilityRules = eligibilityRules;
        this.events = events;
        this.claimNumbers = claimNumbers;
        this.properties = properties;
        this.clock = clock;
    }

    // ================================================================== 1. creation & policy validation

    /** Pre-check used by the UI before the full form is submitted. Never creates anything. */
    @Transactional(readOnly = true)
    public EligibilityResult checkEligibility(String policyNumber, LocalDate lossDate,
                                              BigDecimal claimedAmount, String currency) {
        String normalised = PolicyEligibilityRules.normalise(policyNumber);
        Optional<PolicySnapshot> policy = PolicyEligibilityRules.isWellFormed(normalised)
                ? policies.findByPolicyNumber(normalised).map(p -> new PolicySnapshot(p.getId(), p.getPolicyNumber(),
                        p.getPolicyholderName(), p.getLineOfBusiness().name(), p.getStatus().name(), p.getCurrency(),
                        p.getEffectiveDate(), p.getExpiryDate(), p.isFlaggedForReview()))
                : Optional.empty();
        Optional<String> duplicate = policy.filter(p -> lossDate != null)
                .flatMap(p -> claims.findFirstByPolicyIdAndLossDateAndStatusNotIn(p.policyId(), lossDate, CLOSED))
                .map(Claim::getClaimNumber);
        return eligibilityRules.evaluate(normalised, policy, lossDate, claimedAmount, currency, duplicate,
                LocalDate.now(clock));
    }

    public Claim create(CreateClaim command, Actor actor, String idempotencyKey) {
        if (idempotencyKey != null) {
            Optional<Claim> replay = claims.findByIdempotencyKey(idempotencyKey);
            if (replay.isPresent()) {
                log.info("Idempotent replay of claim creation {} -> {}", idempotencyKey, replay.get().getClaimNumber());
                return replay.get();
            }
        }

        Transition transition = stateMachine.submit(actor.roles());
        var d = command.details();
        EligibilityResult eligibility = checkEligibility(command.policyNumber(), d.lossDate(), d.claimedAmount(), d.currency());
        if (!eligibility.eligible()) {
            throw new PolicyNotEligibleException(eligibility.errors());
        }

        PolicySnapshot policy = eligibility.policy();
        String warnings = eligibility.warnings().stream().map(EligibilityViolation::code).collect(Collectors.joining(","));
        Claim claim = new Claim(claimNumbers.next(), policy.policyId(), policy.policyNumber(), policy.lineOfBusiness(),
                d, LocalDate.now(clock), actor.userId(), idempotencyKey, warnings.isEmpty() ? null : warnings);
        addDocuments(claim, command.documents(), actor);

        try {
            claims.saveAndFlush(claim);
        } catch (DataIntegrityViolationException e) {
            // Lost a race with a concurrent registration for the same policy + loss date.
            throw new PolicyNotEligibleException(List.of(new EligibilityViolation("DUPLICATE_OPEN_CLAIM",
                    EligibilityViolation.Severity.ERROR, "An open claim already exists for this policy and loss date")));
        }
        recordHistoryAndEvents(claim, transition, actor, null, "Claim registered", d.claimedAmount());
        log.info("Claim {} registered on policy {} by {}", claim.getClaimNumber(), claim.getPolicyNumber(), actor.userId());
        return claim;
    }

    // ================================================================== 2. sequential stages

    public Claim verifyDocuments(UUID claimId, VerifyDocuments cmd, Actor actor) {
        return execute(claimId, cmd.expectedVersion(), actor, ClaimAction.COMPLETE_STAGE, null, null,
                cmd.comment(), null, (claim, t) -> {
                    requireStage(t, WorkflowStage.DOCUMENT_VERIFICATION);
                    Set<DocumentType> missing = DocumentRequirements.missing(claim.getLineOfBusiness(),
                            claim.getDocuments().stream().map(ClaimDocument::getDocumentType).toList());
                    if (!missing.isEmpty()) {
                        throw new BusinessRuleException("MANDATORY_DOCUMENTS_MISSING", "Missing mandatory documents "
                                + missing + " for " + claim.getLineOfBusiness() + ". Return the claim to REGISTRATION.");
                    }
                    claim.getDocuments().forEach(doc -> doc.markVerified(actor.userId()));
                });
    }

    public Claim assess(UUID claimId, Assess cmd, Actor actor) {
        return execute(claimId, cmd.expectedVersion(), actor, ClaimAction.COMPLETE_STAGE, null, null,
                cmd.comment(), cmd.assessedAmount(), (claim, t) -> {
                    requireStage(t, WorkflowStage.ASSESSMENT);
                    if (!cmd.coverageConfirmed()) {
                        throw new BusinessRuleException("COVERAGE_NOT_CONFIRMED",
                                "Coverage must be confirmed to complete assessment; reject the claim if the loss is not covered");
                    }
                    requireNonNegative(cmd.assessedAmount(), "assessedAmount");
                    if (cmd.assessedAmount().compareTo(claim.getClaimedAmount()) > 0) {
                        throw new BusinessRuleException("ASSESSED_EXCEEDS_CLAIMED",
                                "Assessed amount cannot exceed the claimed amount " + claim.getClaimedAmount());
                    }
                    claim.recordAssessment(cmd.assessedAmount());
                });
    }

    public Claim approve(UUID claimId, Approve cmd, Actor actor) {
        return execute(claimId, cmd.expectedVersion(), actor, ClaimAction.COMPLETE_STAGE, null, null,
                cmd.comment(), cmd.approvedAmount(), (claim, t) -> {
                    requireStage(t, WorkflowStage.APPROVAL);
                    requireNonNegative(cmd.approvedAmount(), "approvedAmount");
                    if (claim.getAssessedAmount() == null || cmd.approvedAmount().compareTo(claim.getAssessedAmount()) > 0) {
                        throw new BusinessRuleException("APPROVED_EXCEEDS_ASSESSED",
                                "Approved amount cannot exceed the assessed amount " + claim.getAssessedAmount());
                    }
                    BigDecimal limit = properties.workflow().approvalAuthorityLimit();
                    if (cmd.approvedAmount().compareTo(limit) > 0 && !actor.has(ClaimRole.CLAIMS_MANAGER)) {
                        throw new StageAccessDeniedException("Approval of " + cmd.approvedAmount() + " " + claim.getCurrency()
                                + " exceeds the authority limit of " + limit + "; a CLAIMS_MANAGER must approve");
                    }
                    claim.recordApproval(cmd.approvedAmount());
                });
    }

    public Claim settle(UUID claimId, Settle cmd, Actor actor) {
        return execute(claimId, cmd.expectedVersion(), actor, ClaimAction.COMPLETE_STAGE, null, null,
                cmd.comment(), cmd.settledAmount(), (claim, t) -> {
                    requireStage(t, WorkflowStage.SETTLEMENT);
                    if (claim.getApprovedAmount() == null || cmd.settledAmount() == null
                            || cmd.settledAmount().compareTo(claim.getApprovedAmount()) != 0) {
                        throw new BusinessRuleException("SETTLEMENT_AMOUNT_MISMATCH",
                                "Settled amount must equal the approved amount " + claim.getApprovedAmount());
                    }
                    if (cmd.paymentReference() == null || cmd.paymentReference().isBlank()) {
                        throw new BusinessRuleException("PAYMENT_REFERENCE_REQUIRED", "Payment reference is required");
                    }
                    claim.recordSettlement(cmd.settledAmount(), cmd.paymentReference().trim(),
                            cmd.paymentDate() == null ? LocalDate.now(clock) : cmd.paymentDate());
                });
    }

    // ================================================================== 3. rejection, rework, resubmission

    public Claim returnForRework(UUID claimId, ReturnForRework cmd, Actor actor) {
        requireComment(cmd.comment(), "Explain what must be corrected");
        return execute(claimId, cmd.expectedVersion(), actor, ClaimAction.RETURN_FOR_REWORK, cmd.targetStage(),
                cmd.reason().name(), cmd.comment(), null, (claim, t) -> { });
    }

    public Claim reject(UUID claimId, Reject cmd, Actor actor) {
        requireComment(cmd.comment(), "A rejection rationale is required for the decline letter");
        return execute(claimId, cmd.expectedVersion(), actor, ClaimAction.REJECT, null, cmd.reason().name(),
                cmd.comment(), null, (claim, t) -> { });
    }

    public Claim resubmit(UUID claimId, Resubmit cmd, Actor actor) {
        requireComment(cmd.comment(), "Describe what was corrected");
        return execute(claimId, cmd.expectedVersion(), actor, ClaimAction.RESUBMIT, null, null, cmd.comment(),
                null, (claim, t) -> {
                    if (cmd.details() != null) {
                        BigDecimal amount = cmd.details().claimedAmount();
                        if (amount == null || amount.signum() <= 0) {
                            throw new BusinessRuleException("INVALID_CLAIMED_AMOUNT", "Claimed amount must be greater than zero");
                        }
                        claim.applyDetails(cmd.details());
                    }
                    addDocuments(claim, cmd.documents(), actor);
                    claim.recordAssessment(null); // everything downstream is re-done
                });
    }

    public Claim withdraw(UUID claimId, Withdraw cmd, Actor actor) {
        requireComment(cmd.comment(), "Record why the customer withdrew");
        return execute(claimId, cmd.expectedVersion(), actor, ClaimAction.WITHDRAW, null, null, cmd.comment(),
                null, (claim, t) -> { });
    }

    public Claim reopen(UUID claimId, Reopen cmd, Actor actor) {
        requireComment(cmd.comment(), "Record the appeal grounds");
        return execute(claimId, cmd.expectedVersion(), actor, ClaimAction.REOPEN, null, "APPEAL", cmd.comment(),
                null, (claim, t) -> {
                    Instant deadline = claim.getClosedAt().plus(Duration.ofDays(properties.workflow().reopenWindowDays()));
                    if (Instant.now(clock).isAfter(deadline)) {
                        throw new BusinessRuleException("REOPEN_WINDOW_CLOSED", "Rejected claims can only be reopened within "
                                + properties.workflow().reopenWindowDays() + " days of rejection");
                    }
                });
    }

    // ================================================================== internals

    @FunctionalInterface
    private interface StageWork {
        void apply(Claim claim, Transition transition);
    }

    private Claim execute(UUID claimId, long expectedVersion, Actor actor, ClaimAction action, WorkflowStage reworkTarget,
                          String reasonCode, String comment, BigDecimal amount, StageWork work) {
        Claim claim = claims.findWithDocumentsById(claimId).orElseThrow(() -> new ClaimNotFoundException(claimId));
        if (claim.getVersion() != expectedVersion) {
            throw new ClaimConcurrencyException(claim.getClaimNumber(), expectedVersion, claim.getVersion());
        }

        var state = new ClaimStateMachine.State(claim.getStatus(), claim.getCurrentStage(), claim.getReworkCount());
        Transition transition = stateMachine.apply(state, action, actor.roles(), reworkTarget);

        if (action == ClaimAction.COMPLETE_STAGE) {
            SegregationOfDuties.check(transition.fromStage(), actor.userId(), lastActorByStage(claim.getId()));
        }
        work.apply(claim, transition);
        claim.applyTransition(transition, reasonCode, comment);
        // The claim is managed: flush (not merge) so new child documents are persisted exactly once and
        // @Version conflicts surface inside this transaction.
        claims.flush();

        recordHistoryAndEvents(claim, transition, actor, reasonCode, comment, amount);
        log.info("Claim {} {}: {}@{} -> {}@{} by {}", claim.getClaimNumber(), action, transition.fromStatus(),
                transition.fromStage(), transition.toStatus(), transition.toStage(), actor.userId());
        return claim;
    }

    private void recordHistoryAndEvents(Claim claim, Transition t, Actor actor, String reasonCode, String comment,
                                        BigDecimal amount) {
        int sequence = history.maxSequenceNo(claim.getId()) + 1;
        history.save(new ClaimStatusHistory(claim.getId(), sequence, t, actor.userId(), actor.rolesAsString(),
                reasonCode, comment, amount));
        events.recordTransition(claim, t, actor, reasonCode, comment);
    }

    /** Who most recently completed each stage — input to the four-eyes check. */
    private Map<WorkflowStage, String> lastActorByStage(UUID claimId) {
        Map<WorkflowStage, String> result = new EnumMap<>(WorkflowStage.class);
        for (ClaimStatusHistory h : history.findByClaimIdOrderBySequenceNoAsc(claimId)) {
            switch (h.getAction()) {
                case SUBMIT, RESUBMIT -> result.put(WorkflowStage.REGISTRATION, h.getActorId());
                case COMPLETE_STAGE -> result.put(h.getFromStage(), h.getActorId());
                default -> { }
            }
        }
        return result;
    }

    private static void addDocuments(Claim claim, List<NewDocument> documents, Actor actor) {
        if (documents == null) {
            return;
        }
        documents.forEach(d -> claim.addDocument(d.documentType(), d.fileName(), d.storageReference(), actor.userId()));
    }

    private static void requireStage(Transition t, WorkflowStage expected) {
        if (t.fromStage() != expected) {
            throw new WorkflowViolationException("WRONG_STAGE_ENDPOINT",
                    "Claim is at " + t.fromStage() + "; use the " + t.fromStage() + " endpoint");
        }
    }

    private static void requireNonNegative(BigDecimal value, String field) {
        if (value == null || value.signum() < 0) {
            throw new BusinessRuleException("INVALID_AMOUNT", field + " must be zero or greater");
        }
    }

    private static void requireComment(String comment, String hint) {
        if (comment == null || comment.isBlank()) {
            throw new BusinessRuleException("COMMENT_REQUIRED", hint);
        }
    }
}
