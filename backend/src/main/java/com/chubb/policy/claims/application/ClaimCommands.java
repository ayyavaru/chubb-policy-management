package com.chubb.policy.claims.application;

import com.chubb.policy.claims.domain.ClaimDetails;
import com.chubb.policy.claims.workflow.DocumentType;
import com.chubb.policy.claims.workflow.RejectionReason;
import com.chubb.policy.claims.workflow.ReworkReason;
import com.chubb.policy.claims.workflow.WorkflowStage;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Application-layer commands. Validated for shape at the API boundary, for business rules in {@link ClaimService}. */
public final class ClaimCommands {

    private ClaimCommands() {}

    public record NewDocument(DocumentType documentType, String fileName, String storageReference) {}

    public record CreateClaim(String policyNumber, ClaimDetails details, List<NewDocument> documents) {}

    public record VerifyDocuments(long expectedVersion, String comment) {}

    public record Assess(long expectedVersion, BigDecimal assessedAmount, boolean coverageConfirmed, String comment) {}

    public record Approve(long expectedVersion, BigDecimal approvedAmount, String comment) {}

    public record Settle(long expectedVersion, BigDecimal settledAmount, String paymentReference,
                         LocalDate paymentDate, String comment) {}

    public record ReturnForRework(long expectedVersion, WorkflowStage targetStage, ReworkReason reason, String comment) {}

    public record Reject(long expectedVersion, RejectionReason reason, String comment) {}

    /** {@code details} is optional: null keeps the current details and only adds documents. */
    public record Resubmit(long expectedVersion, ClaimDetails details, List<NewDocument> documents, String comment) {}

    public record Withdraw(long expectedVersion, String comment) {}

    public record Reopen(long expectedVersion, String comment) {}
}
