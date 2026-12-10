package com.chubb.policy.claims;

import com.chubb.policy.claims.application.*;
import com.chubb.policy.claims.application.ClaimCommands.*;
import com.chubb.policy.claims.domain.Claim;
import com.chubb.policy.claims.domain.ClaimDetails;
import com.chubb.policy.claims.infrastructure.ClaimStatusHistoryRepository;
import com.chubb.policy.claims.infrastructure.OutboxEventRepository;
import com.chubb.policy.claims.workflow.*;
import com.chubb.policy.domain.LineOfBusiness;
import com.chubb.policy.domain.Policy;
import com.chubb.policy.domain.PolicyStatus;
import com.chubb.policy.infrastructure.PolicyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static com.chubb.policy.claims.workflow.ClaimRole.*;
import static org.junit.jupiter.api.Assertions.*;

/** End-to-end service tests against H2: real transactions, state machine, history and outbox. */
@SpringBootTest
@ActiveProfiles("test")
class ClaimWorkflowIntegrationTest {

    private static final AtomicInteger SEQ = new AtomicInteger(900_000);

    @Autowired ClaimService service;
    @Autowired ClaimQueryService queries;
    @Autowired PolicyRepository policies;
    @Autowired ClaimStatusHistoryRepository history;
    @Autowired OutboxEventRepository outbox;

    private final Actor initiator = new Actor("ivy.initiator", Set.of(CLAIM_INITIATOR));
    private final Actor verifier = new Actor("dev.verifier", Set.of(DOCUMENT_VERIFIER));
    private final Actor assessor = new Actor("asha.assessor", Set.of(CLAIMS_ASSESSOR));
    private final Actor approver = new Actor("arun.approver", Set.of(CLAIMS_APPROVER));
    private final Actor manager = new Actor("mei.manager", Set.of(CLAIMS_MANAGER));
    private final Actor finance = new Actor("fin.officer", Set.of(FINANCE_OFFICER));

    private Policy policy;

    @BeforeEach
    void seedPolicy() {
        String number = "POL-2026-%06d".formatted(SEQ.incrementAndGet());
        policy = policies.save(new Policy(number, "Aster Holdings", LineOfBusiness.CASUALTY, PolicyStatus.ACTIVE,
                new BigDecimal("50000"), "SGD", LocalDate.now().minusMonths(6), LocalDate.now().plusMonths(6),
                "Singapore", "R. Chen"));
    }

    private Claim register(BigDecimal amount, List<NewDocument> docs) {
        ClaimDetails details = new ClaimDetails("Aster Holdings", "claims@aster.example", LocalDate.now().minusDays(2),
                "THIRD_PARTY_INJURY", "Visitor slipped in the warehouse loading bay", "Singapore", amount, "SGD");
        return service.create(new CreateClaim(policy.getPolicyNumber(), details, docs), initiator, null);
    }

    private static List<NewDocument> casualtyDocs() {
        return List.of(new NewDocument(DocumentType.CLAIM_FORM, "form.pdf", "s3://claims/form.pdf"),
                new NewDocument(DocumentType.BANK_DETAILS, "bank.pdf", "s3://claims/bank.pdf"),
                new NewDocument(DocumentType.INCIDENT_REPORT, "incident.pdf", "s3://claims/incident.pdf"));
    }

    @Test
    void happyPathSettlesAndWritesAuditAndEvents() {
        Claim c = register(new BigDecimal("12000"), casualtyDocs());
        assertTrue(c.getClaimNumber().startsWith("CLM-"));
        assertEquals(ClaimStatus.PENDING_DOCUMENT_VERIFICATION, c.getStatus());

        c = service.verifyDocuments(c.getId(), new VerifyDocuments(c.getVersion(), "All present"), verifier);
        c = service.assess(c.getId(), new Assess(c.getVersion(), new BigDecimal("10000"), true, "Liability accepted"), assessor);
        c = service.approve(c.getId(), new Approve(c.getVersion(), new BigDecimal("10000"), null), approver);
        c = service.settle(c.getId(), new Settle(c.getVersion(), new BigDecimal("10000"), "PAY-778899", null, null), finance);

        assertEquals(ClaimStatus.SETTLED, c.getStatus());
        assertNotNull(c.getClosedAt());
        assertEquals(5, history.findByClaimIdOrderBySequenceNoAsc(c.getId()).size());
        java.util.UUID claimId = c.getId();
        assertTrue(outbox.findAll().stream().anyMatch(e -> e.getAggregateId().equals(claimId)
                && e.getEventType().equals("CLAIM_SETTLED")));
    }

    @Test
    void ineligiblePolicyIsRefused() {
        ClaimDetails details = new ClaimDetails("X", null, LocalDate.now().minusDays(1), "FIRE", "Fire in the kitchen",
                null, BigDecimal.TEN, "USD");
        PolicyNotEligibleException ex = assertThrows(PolicyNotEligibleException.class, () ->
                service.create(new CreateClaim(policy.getPolicyNumber(), details, List.of()), initiator, null));
        assertTrue(ex.violations().stream().anyMatch(v -> v.code().equals("CURRENCY_MISMATCH")));
    }

    @Test
    void duplicateOpenClaimIsRefusedAndIdempotencyKeyReplays() {
        ClaimDetails details = new ClaimDetails("Aster", null, LocalDate.now().minusDays(1), "FIRE",
                "Fire in the kitchen area", null, BigDecimal.TEN, "SGD");
        Claim first = service.create(new CreateClaim(policy.getPolicyNumber(), details, List.of()), initiator, "key-" + SEQ.get());
        Claim replay = service.create(new CreateClaim(policy.getPolicyNumber(), details, List.of()), initiator, "key-" + SEQ.get());
        assertEquals(first.getId(), replay.getId());
        assertThrows(PolicyNotEligibleException.class, () ->
                service.create(new CreateClaim(policy.getPolicyNumber(), details, List.of()), initiator, null));
    }

    @Test
    void missingDocumentsForceReworkThenResubmissionRerunsVerification() {
        Claim c = register(new BigDecimal("5000"), List.of(
                new NewDocument(DocumentType.CLAIM_FORM, "form.pdf", "s3://claims/form.pdf")));
        long v = c.getVersion();
        BusinessRuleException missing = assertThrows(BusinessRuleException.class,
                () -> service.verifyDocuments(c.getId(), new VerifyDocuments(v, null), verifier));
        assertEquals("MANDATORY_DOCUMENTS_MISSING", missing.code());

        Claim back = service.returnForRework(c.getId(), new ReturnForRework(v, WorkflowStage.REGISTRATION,
                ReworkReason.MISSING_DOCUMENTS, "Upload bank details and incident report"), verifier);
        assertEquals(ClaimStatus.REWORK_REQUIRED, back.getStatus());
        assertEquals(WorkflowStage.REGISTRATION, back.getCurrentStage());
        assertEquals(1, back.getReworkCount());

        Claim resubmitted = service.resubmit(c.getId(), new Resubmit(back.getVersion(), null, List.of(
                new NewDocument(DocumentType.BANK_DETAILS, "bank.pdf", "s3://b"),
                new NewDocument(DocumentType.INCIDENT_REPORT, "inc.pdf", "s3://i")), "Documents added"), initiator);
        assertEquals(ClaimStatus.PENDING_DOCUMENT_VERIFICATION, resubmitted.getStatus());

        Claim verified = service.verifyDocuments(c.getId(), new VerifyDocuments(resubmitted.getVersion(), null), verifier);
        assertEquals(ClaimStatus.PENDING_ASSESSMENT, verified.getStatus());
    }

    @Test
    void approverReturnsToAssessmentAndAssessorReassesses() {
        Claim c = register(new BigDecimal("8000"), casualtyDocs());
        c = service.verifyDocuments(c.getId(), new VerifyDocuments(c.getVersion(), null), verifier);
        c = service.assess(c.getId(), new Assess(c.getVersion(), new BigDecimal("8000"), true, null), assessor);
        c = service.returnForRework(c.getId(), new ReturnForRework(c.getVersion(), WorkflowStage.ASSESSMENT,
                ReworkReason.AMOUNT_DISCREPANCY, "Apply the policy deductible"), approver);
        assertEquals(WorkflowStage.ASSESSMENT, c.getCurrentStage());
        assertEquals(WorkflowStage.APPROVAL, c.getReworkRequestedFrom());

        c = service.assess(c.getId(), new Assess(c.getVersion(), new BigDecimal("7500"), true, "Deductible applied"), assessor);
        assertEquals(ClaimStatus.PENDING_APPROVAL, c.getStatus());
        assertNull(c.getApprovedAmount());
    }

    @Test
    void rejectionIsTerminalAndManagerCanReopen() {
        Claim c = register(new BigDecimal("3000"), casualtyDocs());
        c = service.verifyDocuments(c.getId(), new VerifyDocuments(c.getVersion(), null), verifier);
        c = service.reject(c.getId(), new Reject(c.getVersion(), RejectionReason.POLICY_EXCLUSION_APPLIES,
                "Exclusion 4.2 applies"), assessor);
        assertEquals(ClaimStatus.REJECTED, c.getStatus());
        java.util.UUID claimId = c.getId();
        long v = c.getVersion();
        assertThrows(WorkflowViolationException.class, () ->
                service.assess(claimId, new Assess(v, BigDecimal.ONE, true, null), assessor));

        Claim reopened = service.reopen(claimId, new Reopen(v, "Customer appeal with new evidence"), manager);
        assertEquals(ClaimStatus.REWORK_REQUIRED, reopened.getStatus());
        assertEquals(WorkflowStage.REGISTRATION, reopened.getCurrentStage());
        assertNull(reopened.getClosedAt());
    }

    @Test
    void controlsAuthorityFourEyesAndStaleVersion() {
        Actor dualRole = new Actor("sam.dual", Set.of(CLAIMS_ASSESSOR, CLAIMS_APPROVER));
        Claim c = register(new BigDecimal("40000"), casualtyDocs());
        c = service.verifyDocuments(c.getId(), new VerifyDocuments(c.getVersion(), null), verifier);
        c = service.assess(c.getId(), new Assess(c.getVersion(), new BigDecimal("40000"), true, null), dualRole);
        java.util.UUID claimId = c.getId();
        long v = c.getVersion();

        assertThrows(StageAccessDeniedException.class, () ->
                service.approve(claimId, new Approve(v, new BigDecimal("40000"), null), dualRole));
        assertThrows(ClaimConcurrencyException.class, () ->
                service.approve(claimId, new Approve(v - 1, new BigDecimal("40000"), null), approver));
        assertThrows(BusinessRuleException.class, () ->
                service.approve(claimId, new Approve(v, new BigDecimal("50000"), null), approver));

        Claim approved = service.approve(claimId, new Approve(v, new BigDecimal("40000"), null), approver);
        assertEquals(ClaimStatus.PENDING_SETTLEMENT, approved.getStatus());
        assertTrue(queries.get(claimId, finance).availableActions().contains(ClaimAction.COMPLETE_STAGE));
    }
}
