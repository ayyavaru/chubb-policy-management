package com.chubb.policy.claims.domain;

import com.chubb.policy.claims.workflow.ClaimAction;
import com.chubb.policy.claims.workflow.ClaimStatus;
import com.chubb.policy.claims.workflow.Transition;
import com.chubb.policy.claims.workflow.WorkflowStage;
import jakarta.persistence.*;
import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Immutable audit record of one workflow action. Never updated or deleted by the application. */
@Entity
@Table(name = "claim_status_history")
public class ClaimStatusHistory implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "claim_id", nullable = false)
    private UUID claimId;

    @Column(name = "sequence_no", nullable = false)
    private int sequenceNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ClaimAction action;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 40)
    private ClaimStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 40)
    private ClaimStatus toStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_stage", length = 30)
    private WorkflowStage fromStage;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_stage", nullable = false, length = 30)
    private WorkflowStage toStage;

    @Column(name = "actor_id", nullable = false, length = 80)
    private String actorId;

    @Column(name = "actor_roles", nullable = false, length = 200)
    private String actorRoles;

    @Column(name = "reason_code", length = 40)
    private String reasonCode;

    @Column(length = 2000)
    private String comment;

    @Column(precision = 16, scale = 2)
    private BigDecimal amount;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    protected ClaimStatusHistory() {
    }

    @Transient
    private boolean isNew = true;

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNew = false;
    }


    public ClaimStatusHistory(UUID claimId, int sequenceNo, Transition t, String actorId, String actorRoles,
                              String reasonCode, String comment, BigDecimal amount) {
        this.id = UUID.randomUUID();
        this.claimId = claimId;
        this.sequenceNo = sequenceNo;
        this.action = t.action();
        this.fromStatus = t.fromStatus();
        this.toStatus = t.toStatus();
        this.fromStage = t.fromStage();
        this.toStage = t.toStage();
        this.actorId = actorId;
        this.actorRoles = actorRoles;
        this.reasonCode = reasonCode;
        this.comment = comment;
        this.amount = amount;
        this.occurredAt = Instant.now();
    }

    @Override
    public UUID getId() { return id; }
    public UUID getClaimId() { return claimId; }
    public int getSequenceNo() { return sequenceNo; }
    public ClaimAction getAction() { return action; }
    public ClaimStatus getFromStatus() { return fromStatus; }
    public ClaimStatus getToStatus() { return toStatus; }
    public WorkflowStage getFromStage() { return fromStage; }
    public WorkflowStage getToStage() { return toStage; }
    public String getActorId() { return actorId; }
    public String getActorRoles() { return actorRoles; }
    public String getReasonCode() { return reasonCode; }
    public String getComment() { return comment; }
    public BigDecimal getAmount() { return amount; }
    public Instant getOccurredAt() { return occurredAt; }
}
