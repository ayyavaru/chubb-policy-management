package com.chubb.policy.claims.api;

import com.chubb.policy.claims.application.ClaimCommands;
import com.chubb.policy.claims.application.ClaimQueryService.ClaimView;
import com.chubb.policy.claims.domain.Claim;
import com.chubb.policy.claims.domain.ClaimDetails;
import com.chubb.policy.claims.domain.ClaimDocument;
import com.chubb.policy.claims.domain.ClaimStatusHistory;
import com.chubb.policy.claims.eligibility.EligibilityResult;
import com.chubb.policy.claims.eligibility.EligibilityViolation;
import com.chubb.policy.claims.eligibility.PolicySnapshot;
import com.chubb.policy.claims.workflow.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Request/response contracts for {@code /api/v1/claims}. Kept separate from entities on purpose. */
public final class ClaimDtos {

    private ClaimDtos() {}

    // ------------------------------------------------------------------ requests

    public record EligibilityRequest(
            @NotBlank String policyNumber,
            @NotNull @PastOrPresent LocalDate lossDate,
            @Positive BigDecimal claimedAmount,
            @Pattern(regexp = "^[A-Za-z]{3}$") String currency) {}

    public record DocumentRequest(
            @NotNull DocumentType documentType,
            @NotBlank @Size(max = 200) String fileName,
            @NotBlank @Size(max = 500) String storageReference) {

        ClaimCommands.NewDocument toCommand() {
            return new ClaimCommands.NewDocument(documentType, fileName.trim(), storageReference.trim());
        }
    }

    public record ClaimDetailsRequest(
            @NotBlank @Size(max = 160) String claimantName,
            @Email @Size(max = 254) String claimantEmail,
            @NotNull @PastOrPresent LocalDate lossDate,
            @NotBlank @Size(max = 60) String lossCause,
            @NotBlank @Size(min = 10, max = 4000) String lossDescription,
            @Size(max = 200) String lossLocation,
            @NotNull @Positive @Digits(integer = 14, fraction = 2) BigDecimal claimedAmount,
            @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") String currency) {

        ClaimDetails toDetails() {
            return new ClaimDetails(claimantName.trim(), claimantEmail, lossDate, lossCause.trim(),
                    lossDescription.trim(), lossLocation, claimedAmount, currency);
        }
    }

    public record CreateClaimRequest(
            @NotBlank String policyNumber,
            @NotNull @Valid ClaimDetailsRequest details,
            @Size(max = 30) List<@Valid DocumentRequest> documents) {

        ClaimCommands.CreateClaim toCommand() {
            return new ClaimCommands.CreateClaim(policyNumber, details.toDetails(),
                    documents == null ? List.of() : documents.stream().map(DocumentRequest::toCommand).toList());
        }
    }

    public record VerifyDocumentsRequest(@NotNull Long expectedVersion, @Size(max = 2000) String comment) {}

    public record AssessmentRequest(
            @NotNull Long expectedVersion,
            @NotNull @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal assessedAmount,
            @NotNull Boolean coverageConfirmed,
            @Size(max = 2000) String comment) {}

    public record ApprovalRequest(
            @NotNull Long expectedVersion,
            @NotNull @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal approvedAmount,
            @Size(max = 2000) String comment) {}

    public record SettlementRequest(
            @NotNull Long expectedVersion,
            @NotNull @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal settledAmount,
            @NotBlank @Size(max = 60) String paymentReference,
            LocalDate paymentDate,
            @Size(max = 2000) String comment) {}

    public record ReworkRequest(
            @NotNull Long expectedVersion,
            @NotNull WorkflowStage targetStage,
            @NotNull ReworkReason reason,
            @NotBlank @Size(max = 2000) String comment) {}

    public record RejectionRequest(
            @NotNull Long expectedVersion,
            @NotNull RejectionReason reason,
            @NotBlank @Size(max = 2000) String comment) {}

    public record ResubmissionRequest(
            @NotNull Long expectedVersion,
            @Valid ClaimDetailsRequest details,
            @Size(max = 30) List<@Valid DocumentRequest> documents,
            @NotBlank @Size(max = 2000) String comment) {

        ClaimCommands.Resubmit toCommand() {
            return new ClaimCommands.Resubmit(expectedVersion, details == null ? null : details.toDetails(),
                    documents == null ? List.of() : documents.stream().map(DocumentRequest::toCommand).toList(), comment);
        }
    }

    public record CommentRequest(@NotNull Long expectedVersion, @NotBlank @Size(max = 2000) String comment) {}

    // ------------------------------------------------------------------ responses

    public record PolicySummaryResponse(UUID policyId, String policyNumber, String policyholderName,
                                        String lineOfBusiness, String status, String currency,
                                        LocalDate effectiveDate, LocalDate expiryDate,
                                        Set<DocumentType> mandatoryDocuments) {
        static PolicySummaryResponse from(PolicySnapshot p) {
            return p == null ? null : new PolicySummaryResponse(p.policyId(), p.policyNumber(), p.policyholderName(),
                    p.lineOfBusiness(), p.status(), p.currency(), p.effectiveDate(), p.expiryDate(),
                    DocumentRequirements.mandatoryFor(p.lineOfBusiness()));
        }
    }

    public record EligibilityResponse(boolean eligible, PolicySummaryResponse policy, List<EligibilityViolation> violations) {
        static EligibilityResponse from(EligibilityResult r) {
            return new EligibilityResponse(r.eligible(), PolicySummaryResponse.from(r.policy()), r.violations());
        }
    }

    public record DocumentResponse(UUID id, DocumentType documentType, String fileName, String storageReference,
                                   String uploadedBy, Instant uploadedAt, boolean verified, String verifiedBy) {
        static DocumentResponse from(ClaimDocument d) {
            return new DocumentResponse(d.getId(), d.getDocumentType(), d.getFileName(), d.getStorageReference(),
                    d.getUploadedBy(), d.getUploadedAt(), d.isVerified(), d.getVerifiedBy());
        }
    }

    public record ClaimSummaryResponse(UUID id, String claimNumber, String policyNumber, String lineOfBusiness,
                                       String claimantName, LocalDate lossDate, BigDecimal claimedAmount,
                                       String currency, ClaimStatus status, WorkflowStage currentStage,
                                       int reworkCount, Instant updatedAt, long version) {
        static ClaimSummaryResponse from(Claim c) {
            return new ClaimSummaryResponse(c.getId(), c.getClaimNumber(), c.getPolicyNumber(), c.getLineOfBusiness(),
                    c.getClaimantName(), c.getLossDate(), c.getClaimedAmount(), c.getCurrency(), c.getStatus(),
                    c.getCurrentStage(), c.getReworkCount(), c.getUpdatedAt(), c.getVersion());
        }
    }

    public record ClaimResponse(
            UUID id, String claimNumber, UUID policyId, String policyNumber, String lineOfBusiness,
            String claimantName, String claimantEmail, LocalDate lossDate, LocalDate reportedDate,
            String lossCause, String lossDescription, String lossLocation,
            BigDecimal claimedAmount, BigDecimal assessedAmount, BigDecimal approvedAmount, BigDecimal settledAmount,
            String currency, String paymentReference, LocalDate settledOn,
            ClaimStatus status, WorkflowStage currentStage, WorkflowStage reworkRequestedFrom, int reworkCount,
            int maxReworkCycles, String lastReasonCode, String lastComment, List<String> eligibilityWarnings,
            List<DocumentResponse> documents, Set<DocumentType> missingDocuments,
            Set<ClaimAction> availableActions, List<WorkflowStage> reworkTargets,
            String createdBy, Instant createdAt, Instant updatedAt, Instant closedAt, long version) {

        static ClaimResponse from(ClaimView v) {
            Claim c = v.claim();
            List<String> warnings = c.getEligibilityWarnings() == null ? List.of()
                    : Arrays.asList(c.getEligibilityWarnings().split(","));
            return new ClaimResponse(c.getId(), c.getClaimNumber(), c.getPolicyId(), c.getPolicyNumber(),
                    c.getLineOfBusiness(), c.getClaimantName(), c.getClaimantEmail(), c.getLossDate(),
                    c.getReportedDate(), c.getLossCause(), c.getLossDescription(), c.getLossLocation(),
                    c.getClaimedAmount(), c.getAssessedAmount(), c.getApprovedAmount(), c.getSettledAmount(),
                    c.getCurrency(), c.getPaymentReference(), c.getSettledOn(), c.getStatus(), c.getCurrentStage(),
                    c.getReworkRequestedFrom(), c.getReworkCount(), v.maxReworkCycles(), c.getLastReasonCode(),
                    c.getLastComment(), warnings, c.getDocuments().stream().map(DocumentResponse::from).toList(),
                    v.missingDocuments(), v.availableActions(), v.reworkTargets(), c.getCreatedBy(),
                    c.getCreatedAt(), c.getUpdatedAt(), c.getClosedAt(), c.getVersion());
        }
    }

    public record HistoryResponse(int sequenceNo, ClaimAction action, ClaimStatus fromStatus, ClaimStatus toStatus,
                                  WorkflowStage fromStage, WorkflowStage toStage, String actorId, String actorRoles,
                                  String reasonCode, String comment, BigDecimal amount, Instant occurredAt) {
        static HistoryResponse from(ClaimStatusHistory h) {
            return new HistoryResponse(h.getSequenceNo(), h.getAction(), h.getFromStatus(), h.getToStatus(),
                    h.getFromStage(), h.getToStage(), h.getActorId(), h.getActorRoles(), h.getReasonCode(),
                    h.getComment(), h.getAmount(), h.getOccurredAt());
        }
    }

    public record StageDefinition(WorkflowStage stage, int order, String displayName, Set<ClaimRole> ownerRoles,
                                  String endpoint) {}

    public record WorkflowDefinition(List<StageDefinition> stages, List<ClaimStatus> statuses,
                                     List<ReworkReason> reworkReasons, List<RejectionReason> rejectionReasons,
                                     List<DocumentType> documentTypes, int maxReworkCycles,
                                     BigDecimal approvalAuthorityLimit) {}
}
