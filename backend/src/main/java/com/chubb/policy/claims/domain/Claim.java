package com.chubb.policy.claims.domain;

import com.chubb.policy.claims.workflow.ClaimStatus;
import com.chubb.policy.claims.workflow.Transition;
import com.chubb.policy.claims.workflow.WorkflowStage;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Claim aggregate root. State changes go only through {@link #applyTransition}, which is fed by
 * {@link com.chubb.policy.claims.workflow.ClaimStateMachine}; setters for workflow fields are not exposed.
 */
@Entity
@Table(name = "claims")
public class Claim {

    @Id
    private UUID id;

    @Column(name = "claim_number", nullable = false, unique = true, length = 20)
    private String claimNumber;

    @Column(name = "policy_id", nullable = false)
    private UUID policyId;

    @Column(name = "policy_number", nullable = false, length = 30)
    private String policyNumber;

    @Column(name = "line_of_business", nullable = false, length = 20)
    private String lineOfBusiness;

    @Column(name = "claimant_name", nullable = false, length = 160)
    private String claimantName;

    @Column(name = "claimant_email", length = 254)
    private String claimantEmail;

    @Column(name = "loss_date", nullable = false)
    private LocalDate lossDate;

    @Column(name = "reported_date", nullable = false)
    private LocalDate reportedDate;

    @Column(name = "loss_cause", nullable = false, length = 60)
    private String lossCause;

    @Column(name = "loss_description", nullable = false, length = 4000)
    private String lossDescription;

    @Column(name = "loss_location", length = 200)
    private String lossLocation;

    @Column(name = "claimed_amount", nullable = false, precision = 16, scale = 2)
    private BigDecimal claimedAmount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "assessed_amount", precision = 16, scale = 2)
    private BigDecimal assessedAmount;

    @Column(name = "approved_amount", precision = 16, scale = 2)
    private BigDecimal approvedAmount;

    @Column(name = "settled_amount", precision = 16, scale = 2)
    private BigDecimal settledAmount;

    @Column(name = "payment_reference", length = 60)
    private String paymentReference;

    @Column(name = "settled_on")
    private LocalDate settledOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ClaimStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "current_stage", nullable = false, length = 30)
    private WorkflowStage currentStage;

    @Enumerated(EnumType.STRING)
    @Column(name = "rework_requested_from", length = 30)
    private WorkflowStage reworkRequestedFrom;

    @Column(name = "rework_count", nullable = false)
    private int reworkCount;

    @Column(name = "last_reason_code", length = 40)
    private String lastReasonCode;

    @Column(name = "last_comment", length = 2000)
    private String lastComment;

    @Column(name = "eligibility_warnings", length = 1000)
    private String eligibilityWarnings;

    @Column(name = "idempotency_key", unique = true, length = 80)
    private String idempotencyKey;

    @Column(name = "created_by", nullable = false, length = 80)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    /** Wrapper type so Spring Data treats a null version as "new" and persists instead of merging. */
    @Version
    @Column(nullable = false)
    private Long version;

    @OneToMany(mappedBy = "claim", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("uploadedAt ASC")
    private List<ClaimDocument> documents = new ArrayList<>();

    protected Claim() {
    }

    public Claim(String claimNumber, UUID policyId, String policyNumber, String lineOfBusiness,
                 ClaimDetails details, LocalDate reportedDate, String createdBy, String idempotencyKey,
                 String eligibilityWarnings) {
        this.id = UUID.randomUUID();
        this.claimNumber = claimNumber;
        this.policyId = policyId;
        this.policyNumber = policyNumber;
        this.lineOfBusiness = lineOfBusiness;
        this.reportedDate = reportedDate;
        this.createdBy = createdBy;
        this.idempotencyKey = idempotencyKey;
        this.eligibilityWarnings = eligibilityWarnings;
        // A new claim is registered and immediately queued for document verification.
        this.status = ClaimStatus.PENDING_DOCUMENT_VERIFICATION;
        this.currentStage = WorkflowStage.DOCUMENT_VERIFICATION;
        applyDetails(details);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    // ---------------------------------------------------------------- behaviour

    /** Moves the claim to the transition's target, maintaining rework counters and close timestamp. */
    public void applyTransition(Transition transition, String reasonCode, String comment) {
        switch (transition.action()) {
            case RETURN_FOR_REWORK -> {
                reworkRequestedFrom = transition.fromStage();
                reworkCount++;
            }
            case REOPEN -> reworkRequestedFrom = transition.fromStage();
            case COMPLETE_STAGE, RESUBMIT -> reworkRequestedFrom = null;
            default -> { /* no counters */ }
        }
        this.status = transition.toStatus();
        this.currentStage = transition.toStage();
        this.lastReasonCode = reasonCode;
        this.lastComment = comment;
        this.closedAt = status.isTerminal() ? Instant.now() : null;
    }

    /** Initiator corrections during REGISTRATION rework. Policy, loss date and currency are immutable. */
    public void applyDetails(ClaimDetails details) {
        if (this.lossDate != null && !this.lossDate.equals(details.lossDate())) {
            throw new IllegalArgumentException("Loss date cannot be changed after registration; withdraw and register a new claim");
        }
        if (this.currency != null && !this.currency.equalsIgnoreCase(details.currency())) {
            throw new IllegalArgumentException("Claim currency cannot be changed after registration");
        }
        this.claimantName = details.claimantName();
        this.claimantEmail = details.claimantEmail();
        this.lossDate = details.lossDate();
        this.lossCause = details.lossCause();
        this.lossDescription = details.lossDescription();
        this.lossLocation = details.lossLocation();
        this.claimedAmount = details.claimedAmount();
        this.currency = details.currency().toUpperCase(java.util.Locale.ROOT);
    }

    public void recordAssessment(BigDecimal assessedAmount) {
        this.assessedAmount = assessedAmount;
        this.approvedAmount = null; // a fresh assessment always needs fresh approval
    }

    public void recordApproval(BigDecimal approvedAmount) {
        this.approvedAmount = approvedAmount;
    }

    public void recordSettlement(BigDecimal settledAmount, String paymentReference, LocalDate settledOn) {
        this.settledAmount = settledAmount;
        this.paymentReference = paymentReference;
        this.settledOn = settledOn;
    }

    public ClaimDocument addDocument(com.chubb.policy.claims.workflow.DocumentType type, String fileName,
                                     String storageReference, String uploadedBy) {
        ClaimDocument document = new ClaimDocument(this, type, fileName, storageReference, uploadedBy);
        documents.add(document);
        return document;
    }

    // ---------------------------------------------------------------- accessors

    public UUID getId() { return id; }
    public String getClaimNumber() { return claimNumber; }
    public UUID getPolicyId() { return policyId; }
    public String getPolicyNumber() { return policyNumber; }
    public String getLineOfBusiness() { return lineOfBusiness; }
    public String getClaimantName() { return claimantName; }
    public String getClaimantEmail() { return claimantEmail; }
    public LocalDate getLossDate() { return lossDate; }
    public LocalDate getReportedDate() { return reportedDate; }
    public String getLossCause() { return lossCause; }
    public String getLossDescription() { return lossDescription; }
    public String getLossLocation() { return lossLocation; }
    public BigDecimal getClaimedAmount() { return claimedAmount; }
    public String getCurrency() { return currency; }
    public BigDecimal getAssessedAmount() { return assessedAmount; }
    public BigDecimal getApprovedAmount() { return approvedAmount; }
    public BigDecimal getSettledAmount() { return settledAmount; }
    public String getPaymentReference() { return paymentReference; }
    public LocalDate getSettledOn() { return settledOn; }
    public ClaimStatus getStatus() { return status; }
    public WorkflowStage getCurrentStage() { return currentStage; }
    public WorkflowStage getReworkRequestedFrom() { return reworkRequestedFrom; }
    public int getReworkCount() { return reworkCount; }
    public String getLastReasonCode() { return lastReasonCode; }
    public String getLastComment() { return lastComment; }
    public String getEligibilityWarnings() { return eligibilityWarnings; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getClosedAt() { return closedAt; }
    public long getVersion() { return version == null ? 0L : version; }
    public List<ClaimDocument> getDocuments() { return Collections.unmodifiableList(documents); }
}
