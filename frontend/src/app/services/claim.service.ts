import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../core/api.config';
import { Page } from '../models/policy.model';
import {
  Claim, ClaimDetailsInput, ClaimHistoryEntry, ClaimsSummary, ClaimSummary, DocumentInput,
  EligibilityResponse, WorkflowDefinition, WorkflowStage,
} from '../models/claim.model';

export interface ClaimFilters {
  search?: string; status?: string; stage?: string; myQueue: boolean; page: number; size: number;
}

/** Thin client over /api/v1/claims. One method per workflow endpoint. */
@Injectable({ providedIn: 'root' })
export class ClaimService {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE_URL}/claims`;

  workflow(): Observable<WorkflowDefinition> { return this.http.get<WorkflowDefinition>(`${this.base}/workflow`); }
  summary(): Observable<ClaimsSummary> { return this.http.get<ClaimsSummary>(`${this.base}/summary`); }

  list(f: ClaimFilters): Observable<Page<ClaimSummary>> {
    let params = new HttpParams().set('page', f.page).set('size', f.size).set('myQueue', f.myQueue);
    if (f.search) params = params.set('search', f.search);
    if (f.status) params = params.set('status', f.status);
    if (f.stage) params = params.set('stage', f.stage);
    return this.http.get<Page<ClaimSummary>>(this.base, { params });
  }

  get(id: string): Observable<Claim> { return this.http.get<Claim>(`${this.base}/${id}`); }
  history(id: string): Observable<ClaimHistoryEntry[]> { return this.http.get<ClaimHistoryEntry[]>(`${this.base}/${id}/history`); }

  checkEligibility(body: { policyNumber: string; lossDate: string; claimedAmount?: number | null; currency?: string | null }):
    Observable<EligibilityResponse> {
    return this.http.post<EligibilityResponse>(`${this.base}/eligibility`, body);
  }

  create(body: { policyNumber: string; details: ClaimDetailsInput; documents: DocumentInput[] }, idempotencyKey: string):
    Observable<Claim> {
    return this.http.post<Claim>(this.base, body, { headers: { 'Idempotency-Key': idempotencyKey } });
  }

  verifyDocuments(id: string, expectedVersion: number, comment: string) {
    return this.http.post<Claim>(`${this.base}/${id}/document-verification`, { expectedVersion, comment });
  }
  assess(id: string, expectedVersion: number, assessedAmount: number, coverageConfirmed: boolean, comment: string) {
    return this.http.post<Claim>(`${this.base}/${id}/assessment`, { expectedVersion, assessedAmount, coverageConfirmed, comment });
  }
  approve(id: string, expectedVersion: number, approvedAmount: number, comment: string) {
    return this.http.post<Claim>(`${this.base}/${id}/approval`, { expectedVersion, approvedAmount, comment });
  }
  settle(id: string, expectedVersion: number, settledAmount: number, paymentReference: string, paymentDate: string | null, comment: string) {
    return this.http.post<Claim>(`${this.base}/${id}/settlement`, { expectedVersion, settledAmount, paymentReference, paymentDate, comment });
  }
  rework(id: string, expectedVersion: number, targetStage: WorkflowStage, reason: string, comment: string) {
    return this.http.post<Claim>(`${this.base}/${id}/rework`, { expectedVersion, targetStage, reason, comment });
  }
  reject(id: string, expectedVersion: number, reason: string, comment: string) {
    return this.http.post<Claim>(`${this.base}/${id}/rejection`, { expectedVersion, reason, comment });
  }
  resubmit(id: string, expectedVersion: number, details: ClaimDetailsInput | null, documents: DocumentInput[], comment: string) {
    return this.http.post<Claim>(`${this.base}/${id}/resubmission`, { expectedVersion, details, documents, comment });
  }
  withdraw(id: string, expectedVersion: number, comment: string) {
    return this.http.post<Claim>(`${this.base}/${id}/withdrawal`, { expectedVersion, comment });
  }
  reopen(id: string, expectedVersion: number, comment: string) {
    return this.http.post<Claim>(`${this.base}/${id}/reopen`, { expectedVersion, comment });
  }
}
