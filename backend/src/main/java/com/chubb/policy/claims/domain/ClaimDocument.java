package com.chubb.policy.claims.domain;

import com.chubb.policy.claims.workflow.DocumentType;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Metadata for a supporting document. The binary lives in object storage (e.g. S3); only the
 * storage reference is held here.
 */
@Entity
@Table(name = "claim_documents")
public class ClaimDocument {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claim_id", nullable = false)
    private Claim claim;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 30)
    private DocumentType documentType;

    @Column(name = "file_name", nullable = false, length = 200)
    private String fileName;

    @Column(name = "storage_reference", nullable = false, length = 500)
    private String storageReference;

    @Column(name = "uploaded_by", nullable = false, length = 80)
    private String uploadedBy;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    @Column(nullable = false)
    private boolean verified;

    @Column(name = "verified_by", length = 80)
    private String verifiedBy;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    protected ClaimDocument() {
    }

    ClaimDocument(Claim claim, DocumentType documentType, String fileName, String storageReference, String uploadedBy) {
        this.id = UUID.randomUUID();
        this.claim = claim;
        this.documentType = documentType;
        this.fileName = fileName;
        this.storageReference = storageReference;
        this.uploadedBy = uploadedBy;
        this.uploadedAt = Instant.now();
    }

    public void markVerified(String verifier) {
        this.verified = true;
        this.verifiedBy = verifier;
        this.verifiedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public DocumentType getDocumentType() { return documentType; }
    public String getFileName() { return fileName; }
    public String getStorageReference() { return storageReference; }
    public String getUploadedBy() { return uploadedBy; }
    public Instant getUploadedAt() { return uploadedAt; }
    public boolean isVerified() { return verified; }
    public String getVerifiedBy() { return verifiedBy; }
    public Instant getVerifiedAt() { return verifiedAt; }
}
