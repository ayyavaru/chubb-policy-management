import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../core/api.config';
import { Page, Policy, PolicySummary } from '../models/policy.model';

export interface PolicyFilters {
  search?: string; status?: string; lineOfBusiness?: string;
  page: number; size: number; sortBy: string; sortDirection: string;
}

@Injectable({ providedIn: 'root' })
export class PolicyService {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE_URL}/policies`;

  list(f: PolicyFilters): Observable<Page<Policy>> {
    let params = new HttpParams()
      .set('page', f.page).set('size', f.size).set('sortBy', f.sortBy).set('sortDirection', f.sortDirection);
    if (f.search) params = params.set('search', f.search);
    if (f.status) params = params.set('status', f.status);
    if (f.lineOfBusiness) params = params.set('lineOfBusiness', f.lineOfBusiness);
    return this.http.get<Page<Policy>>(this.base, { params });
  }

  summary(): Observable<PolicySummary> {
    return this.http.get<PolicySummary>(`${this.base}/summary`);
  }

  flag(policyIds: string[]): Observable<{ flaggedCount: number; message: string }> {
    return this.http.patch<{ flaggedCount: number; message: string }>(`${this.base}/flag`, { policyIds });
  }
}
