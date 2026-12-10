package com.chubb.policy.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "policies", indexes = {
    @Index(name="idx_policy_number", columnList="policy_number", unique=true),
    @Index(name="idx_policy_status", columnList="status"),
    @Index(name="idx_policy_expiry", columnList="expiry_date"),
    @Index(name="idx_policy_holder", columnList="policyholder_name")
})
public class Policy {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name="policy_number", nullable=false, unique=true, length=30) private String policyNumber;
    @Column(name="policyholder_name", nullable=false, length=160) private String policyholderName;
    @Enumerated(EnumType.STRING) @Column(name="line_of_business", nullable=false, length=20) private LineOfBusiness lineOfBusiness;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=20) private PolicyStatus status;
    @Column(name="premium_amount", nullable=false, precision=16, scale=2) private BigDecimal premiumAmount;
    @Column(name = "currency", length = 3, nullable = false)
    private String currency;
    @Column(name="effective_date", nullable=false) private LocalDate effectiveDate;
    @Column(name="expiry_date", nullable=false) private LocalDate expiryDate;
    @Column(nullable=false, length=40) private String region;
    @Column(nullable=false, length=120) private String underwriter;
    @Column(name="flagged_for_review", nullable=false) private boolean flaggedForReview = false;
    @Column(name="created_at", nullable=false, updatable=false) private Instant createdAt;
    @Column(name="updated_at", nullable=false) private Instant updatedAt;

    @PrePersist void onCreate() { Instant now=Instant.now(); createdAt=now; updatedAt=now; }
    @PreUpdate void onUpdate() { updatedAt=Instant.now(); }
    protected Policy() {}
    public Policy(String policyNumber, String policyholderName, LineOfBusiness lineOfBusiness, PolicyStatus status,
      BigDecimal premiumAmount, String currency, LocalDate effectiveDate, LocalDate expiryDate,
      String region, String underwriter) {
      this.policyNumber=policyNumber; this.policyholderName=policyholderName; this.lineOfBusiness=lineOfBusiness;
      this.status=status; this.premiumAmount=premiumAmount; this.currency=currency; this.effectiveDate=effectiveDate;
      this.expiryDate=expiryDate; this.region=region; this.underwriter=underwriter;
    }
    public UUID getId(){return id;} public String getPolicyNumber(){return policyNumber;}
    public String getPolicyholderName(){return policyholderName;} public LineOfBusiness getLineOfBusiness(){return lineOfBusiness;}
    public PolicyStatus getStatus(){return status;} public BigDecimal getPremiumAmount(){return premiumAmount;}
    public String getCurrency(){return currency;} public LocalDate getEffectiveDate(){return effectiveDate;}
    public LocalDate getExpiryDate(){return expiryDate;} public String getRegion(){return region;}
    public String getUnderwriter(){return underwriter;} public boolean isFlaggedForReview(){return flaggedForReview;}
    public Instant getCreatedAt(){return createdAt;} public Instant getUpdatedAt(){return updatedAt;}
    public void flagForReview(){this.flaggedForReview=true;}
}
