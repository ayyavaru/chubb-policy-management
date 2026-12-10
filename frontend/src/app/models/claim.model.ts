export type ClaimRole =
  | 'CLAIM_INITIATOR' | 'DOCUMENT_VERIFIER' | 'CLAIMS_ASSESSOR'
  | 'CLAIMS_APPROVER' | 'CLAIMS_MANAGER' | 'FINANCE_OFFICER';

export type WorkflowStage = 'REGISTRATION' | 'DOCUMENT_VERIFICATION' | 'ASSESSMENT' | 'APPROVAL' | 'SETTLEMENT';

export type ClaimStatus =
  | 'PENDING_DOCUMENT_VERIFICATION' | 'PENDING_ASSESSMENT' | 'PENDING_APPROVAL' | 'PENDING_SETTLEMENT'
  | 'REWORK_REQUIRED' | 'SETTLED' | 'REJECTED' | 'WITHDRAWN';

export type ClaimAction =
  | 'SUBMIT' | 'COMPLETE_STAGE' | 'RETURN_FOR_REWORK' | 'RESUBMIT' | 'REJECT' | 'WITHDRAW' | 'REOPEN';

export type DocumentType =
  | 'CLAIM_FORM' | 'PHOTOGRAPHS' | 'REPAIR_ESTIMATE' | 'POLICE_REPORT' | 'INCIDENT_REPORT'
  | 'MEDICAL_REPORT' | 'MEDICAL_INVOICE' | 'BILL_OF_LADING' | 'SURVEY_REPORT' | 'COMMERCIAL_INVOICE'
  | 'BANK_DETAILS' | 'OTHER';

export const STAGES: WorkflowStage[] = ['REGISTRATION', 'DOCUMENT_VERIFICATION', 'ASSESSMENT', 'APPROVAL', 'SETTLEMENT'];

export const STAGE_LABELS: Record<WorkflowStage, string> = {
  REGISTRATION: 'Registration',
  DOCUMENT_VERIFICATION: 'Document verification',
  ASSESSMENT: 'Assessment',
  APPROVAL: 'Approval',
  SETTLEMENT: 'Settlement',
};

export interface EligibilityViolation { code: string; severity: 'ERROR' | 'WARNING'; message: string; }

export interface EligibilityResponse {
  eligible: boolean;
  policy: {
    policyId: string; policyNumber: string; policyholderName: string; lineOfBusiness: string; status: string;
    currency: string; effectiveDate: string; expiryDate: string; mandatoryDocuments: DocumentType[];
  } | null;
  violations: EligibilityViolation[];
}

export interface DocumentInput { documentType: DocumentType; fileName: string; storageReference: string; }

export interface ClaimDetailsInput {
  claimantName: string;
  claimantEmail?: string | null;
  lossDate: string;
  lossCause: string;
  lossDescription: string;
  lossLocation?: string | null;
  claimedAmount: number;
  currency: string;
}

export interface ClaimDocument extends DocumentInput {
  id: string; uploadedBy: string; uploadedAt: string; verified: boolean; verifiedBy?: string;
}

export interface ClaimSummary {
  id: string; claimNumber: string; policyNumber: string; lineOfBusiness: string; claimantName: string;
  lossDate: string; claimedAmount: number; currency: string; status: ClaimStatus; currentStage: WorkflowStage;
  reworkCount: number; updatedAt: string; version: number;
}

export interface Claim extends ClaimSummary {
  policyId: string; claimantEmail?: string; reportedDate: string; lossCause: string; lossDescription: string;
  lossLocation?: string; assessedAmount?: number; approvedAmount?: number; settledAmount?: number;
  paymentReference?: string; settledOn?: string; reworkRequestedFrom?: WorkflowStage; maxReworkCycles: number;
  lastReasonCode?: string; lastComment?: string; eligibilityWarnings: string[]; documents: ClaimDocument[];
  missingDocuments: DocumentType[]; availableActions: ClaimAction[]; reworkTargets: WorkflowStage[];
  createdBy: string; createdAt: string; closedAt?: string;
}

export interface ClaimHistoryEntry {
  sequenceNo: number; action: ClaimAction; fromStatus?: ClaimStatus; toStatus: ClaimStatus;
  fromStage?: WorkflowStage; toStage: WorkflowStage; actorId: string; actorRoles: string;
  reasonCode?: string; comment?: string; amount?: number; occurredAt: string;
}

export interface WorkflowDefinition {
  stages: { stage: WorkflowStage; order: number; displayName: string; ownerRoles: ClaimRole[]; endpoint: string }[];
  statuses: ClaimStatus[];
  reworkReasons: string[];
  rejectionReasons: string[];
  documentTypes: DocumentType[];
  maxReworkCycles: number;
  approvalAuthorityLimit: number;
}

export interface ClaimsSummary {
  totalClaims: number;
  openClaims: number;
  countsByStatus: Record<string, number>;
  reworkByStage: Record<string, number>;
}
