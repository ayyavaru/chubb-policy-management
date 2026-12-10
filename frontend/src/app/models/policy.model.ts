export type PolicyStatus = 'ACTIVE' | 'EXPIRED' | 'PENDING' | 'CANCELLED';
export type LineOfBusiness = 'PROPERTY' | 'CASUALTY' | 'ABH' | 'MARINE';

export interface Policy {
  id: string;
  policyNumber: string;
  policyholderName: string;
  lineOfBusiness: LineOfBusiness;
  status: PolicyStatus;
  premiumAmount: number;
  currency: string;
  effectiveDate: string;
  expiryDate: string;
  region: string;
  underwriter: string;
  flaggedForReview: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

export interface PolicySummary {
  totalPolicies: number;
  countsByStatus: Record<string, number>;
  premiumByLineOfBusiness: Record<string, number>;
  expiringInNext30Days: number;
}
