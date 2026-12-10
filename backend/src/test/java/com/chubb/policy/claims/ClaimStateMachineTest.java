package com.chubb.policy.claims;

import com.chubb.policy.claims.workflow.*;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static com.chubb.policy.claims.workflow.ClaimRole.*;
import static com.chubb.policy.claims.workflow.ClaimStatus.*;
import static com.chubb.policy.claims.workflow.WorkflowStage.*;
import static org.junit.jupiter.api.Assertions.*;

class ClaimStateMachineTest {

    private final ClaimStateMachine machine = new ClaimStateMachine(3);

    private static ClaimStateMachine.State at(ClaimStatus status, WorkflowStage stage) {
        return new ClaimStateMachine.State(status, stage, 0);
    }

    @Test
    void happyPathRunsEveryStageInOrder() {
        Transition t = machine.submit(Set.of(CLAIM_INITIATOR));
        assertEquals(PENDING_DOCUMENT_VERIFICATION, t.toStatus());

        t = machine.apply(at(t.toStatus(), t.toStage()), ClaimAction.COMPLETE_STAGE, Set.of(DOCUMENT_VERIFIER), null);
        assertEquals(PENDING_ASSESSMENT, t.toStatus());
        t = machine.apply(at(t.toStatus(), t.toStage()), ClaimAction.COMPLETE_STAGE, Set.of(CLAIMS_ASSESSOR), null);
        assertEquals(PENDING_APPROVAL, t.toStatus());
        t = machine.apply(at(t.toStatus(), t.toStage()), ClaimAction.COMPLETE_STAGE, Set.of(CLAIMS_APPROVER), null);
        assertEquals(PENDING_SETTLEMENT, t.toStatus());
        t = machine.apply(at(t.toStatus(), t.toStage()), ClaimAction.COMPLETE_STAGE, Set.of(FINANCE_OFFICER), null);
        assertEquals(SETTLED, t.toStatus());
        assertEquals(SETTLEMENT, t.toStage());
    }

    @Test
    void onlyStageOwnerCanComplete() {
        assertThrows(StageAccessDeniedException.class, () -> machine.apply(
                at(PENDING_ASSESSMENT, ASSESSMENT), ClaimAction.COMPLETE_STAGE, Set.of(DOCUMENT_VERIFIER), null));
        assertThrows(StageAccessDeniedException.class, () -> machine.submit(Set.of(CLAIMS_ASSESSOR)));
    }

    @Test
    void returnToRegistrationThenResubmitRerunsVerification() {
        Transition back = machine.apply(at(PENDING_APPROVAL, APPROVAL), ClaimAction.RETURN_FOR_REWORK,
                Set.of(CLAIMS_APPROVER), REGISTRATION);
        assertEquals(REWORK_REQUIRED, back.toStatus());
        assertEquals(REGISTRATION, back.toStage());

        Transition resubmitted = machine.apply(new ClaimStateMachine.State(REWORK_REQUIRED, REGISTRATION, 1),
                ClaimAction.RESUBMIT, Set.of(CLAIM_INITIATOR), null);
        assertEquals(PENDING_DOCUMENT_VERIFICATION, resubmitted.toStatus());
    }

    @Test
    void reworkAtAssessmentIsCompletedByAssessorAndReturnsToApproval() {
        Transition back = machine.apply(at(PENDING_APPROVAL, APPROVAL), ClaimAction.RETURN_FOR_REWORK,
                Set.of(CLAIMS_APPROVER), ASSESSMENT);
        assertEquals(ASSESSMENT, back.toStage());

        Transition reassessed = machine.apply(new ClaimStateMachine.State(REWORK_REQUIRED, ASSESSMENT, 1),
                ClaimAction.COMPLETE_STAGE, Set.of(CLAIMS_ASSESSOR), null);
        assertEquals(PENDING_APPROVAL, reassessed.toStatus());
    }

    @Test
    void reworkTargetMustBeEarlierStage() {
        WorkflowViolationException ex = assertThrows(WorkflowViolationException.class, () -> machine.apply(
                at(PENDING_ASSESSMENT, ASSESSMENT), ClaimAction.RETURN_FOR_REWORK, Set.of(CLAIMS_ASSESSOR), APPROVAL));
        assertEquals("INVALID_REWORK_TARGET", ex.code());
    }

    @Test
    void reworkLimitForcesDecision() {
        WorkflowViolationException ex = assertThrows(WorkflowViolationException.class, () -> machine.apply(
                new ClaimStateMachine.State(PENDING_ASSESSMENT, ASSESSMENT, 3),
                ClaimAction.RETURN_FOR_REWORK, Set.of(CLAIMS_ASSESSOR), REGISTRATION));
        assertEquals("REWORK_LIMIT_REACHED", ex.code());
    }

    @Test
    void rejectionIsTerminalAndNotAllowedAtSettlement() {
        Transition rejected = machine.apply(at(PENDING_ASSESSMENT, ASSESSMENT), ClaimAction.REJECT,
                Set.of(CLAIMS_ASSESSOR), null);
        assertEquals(REJECTED, rejected.toStatus());
        assertTrue(REJECTED.isTerminal());

        assertThrows(WorkflowViolationException.class, () -> machine.apply(
                at(PENDING_SETTLEMENT, SETTLEMENT), ClaimAction.REJECT, Set.of(FINANCE_OFFICER), null));
        assertThrows(WorkflowViolationException.class, () -> machine.apply(
                at(REJECTED, ASSESSMENT), ClaimAction.COMPLETE_STAGE, Set.of(CLAIMS_ASSESSOR), null));
    }

    @Test
    void managerCanReopenRejectedClaim() {
        assertThrows(StageAccessDeniedException.class, () -> machine.apply(
                at(REJECTED, APPROVAL), ClaimAction.REOPEN, Set.of(CLAIMS_APPROVER), null));
        Transition reopened = machine.apply(at(REJECTED, APPROVAL), ClaimAction.REOPEN, Set.of(CLAIMS_MANAGER), null);
        assertEquals(REWORK_REQUIRED, reopened.toStatus());
        assertEquals(REGISTRATION, reopened.toStage());
    }

    @Test
    void withdrawalOnlyBeforeSettlement() {
        assertEquals(WITHDRAWN, machine.apply(at(PENDING_APPROVAL, APPROVAL), ClaimAction.WITHDRAW,
                Set.of(CLAIM_INITIATOR), null).toStatus());
        assertThrows(WorkflowViolationException.class, () -> machine.apply(
                at(PENDING_SETTLEMENT, SETTLEMENT), ClaimAction.WITHDRAW, Set.of(CLAIM_INITIATOR), null));
    }

    @Test
    void initiatorCannotCompleteRegistrationRework() {
        assertThrows(WorkflowViolationException.class, () -> machine.apply(
                new ClaimStateMachine.State(REWORK_REQUIRED, REGISTRATION, 1),
                ClaimAction.COMPLETE_STAGE, Set.of(CLAIM_INITIATOR), null));
    }

    @Test
    void availableActionsReflectRoleAndState() {
        Set<ClaimAction> approver = machine.availableActions(at(PENDING_APPROVAL, APPROVAL), Set.of(CLAIMS_APPROVER));
        assertEquals(Set.of(ClaimAction.COMPLETE_STAGE, ClaimAction.RETURN_FOR_REWORK, ClaimAction.REJECT), approver);

        Set<ClaimAction> initiator = machine.availableActions(
                new ClaimStateMachine.State(REWORK_REQUIRED, REGISTRATION, 1), Set.of(CLAIM_INITIATOR));
        assertEquals(Set.of(ClaimAction.RESUBMIT, ClaimAction.WITHDRAW), initiator);

        assertTrue(machine.availableActions(at(SETTLED, SETTLEMENT), Set.of(ClaimRole.values())).isEmpty());
    }

    @Test
    void segregationOfDutiesBlocksSelfApproval() {
        var lastActors = java.util.Map.of(ASSESSMENT, "jane.doe");
        assertThrows(StageAccessDeniedException.class,
                () -> SegregationOfDuties.check(APPROVAL, "JANE.DOE", lastActors));
        SegregationOfDuties.check(APPROVAL, "raj.kumar", lastActors);
    }

    @Test
    void mandatoryDocumentsDependOnLineOfBusiness() {
        assertEquals(Set.of(DocumentType.BILL_OF_LADING, DocumentType.SURVEY_REPORT, DocumentType.COMMERCIAL_INVOICE),
                DocumentRequirements.missing("MARINE", Set.of(DocumentType.CLAIM_FORM, DocumentType.BANK_DETAILS)));
        assertTrue(DocumentRequirements.missing("CASUALTY", Set.of(DocumentType.CLAIM_FORM,
                DocumentType.BANK_DETAILS, DocumentType.INCIDENT_REPORT)).isEmpty());
    }
}
