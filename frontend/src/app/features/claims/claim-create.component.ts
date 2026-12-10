import { CommonModule } from '@angular/common';
import { Component, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ApiProblem, toProblem } from '../../core/problem';
import { ClaimDetailsInput, DocumentInput, EligibilityResponse } from '../../models/claim.model';
import { ClaimService } from '../../services/claim.service';
import { codeLabel } from './claim-labels';
import { DocumentPickerComponent } from './document-picker.component';

/**
 * Two-step registration:
 *  1. policy number + loss date → server-side eligibility check (format, existence, in force, cover period,
 *     duplicates); the result fixes the currency and the mandatory documents for the line of business;
 *  2. claim details + documents → POST /claims with an Idempotency-Key so a double click cannot create two claims.
 */
@Component({
  selector: 'app-claim-create',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, DocumentPickerComponent],
  templateUrl: './claim-create.component.html',
})
export class ClaimCreateComponent {
  private readonly api = inject(ClaimService);
  private readonly router = inject(Router);
  readonly label = codeLabel;
  readonly today = new Date().toISOString().slice(0, 10);
  readonly lossCauses = ['FIRE', 'FLOOD', 'STORM', 'THEFT', 'WATER_DAMAGE', 'ACCIDENTAL_DAMAGE', 'THIRD_PARTY_INJURY',
    'BODILY_INJURY', 'ILLNESS', 'CARGO_DAMAGE', 'CARGO_LOSS', 'OTHER'];

  policyNumber = '';
  lossDate = '';
  eligibility: EligibilityResponse | null = null;
  checking = false;

  details: ClaimDetailsInput = this.blankDetails();
  documents: DocumentInput[] = [];
  submitting = false;
  problem: ApiProblem | null = null;
  private idempotencyKey = crypto.randomUUID();

  get errors() { return this.eligibility?.violations.filter(v => v.severity === 'ERROR') ?? []; }
  get warnings() { return this.eligibility?.violations.filter(v => v.severity === 'WARNING') ?? []; }

  checkPolicy(): void {
    this.problem = null;
    this.eligibility = null;
    this.checking = true;
    this.api.checkEligibility({ policyNumber: this.policyNumber.trim(), lossDate: this.lossDate }).subscribe({
      next: r => {
        this.checking = false;
        this.eligibility = r;
        if (r.eligible && r.policy) {
          this.details = { ...this.details, lossDate: this.lossDate, currency: r.policy.currency,
            claimantName: this.details.claimantName || r.policy.policyholderName };
        }
      },
      error: e => { this.checking = false; this.problem = toProblem(e); },
    });
  }

  resetPolicy(): void {
    this.eligibility = null;
    this.idempotencyKey = crypto.randomUUID();
  }

  submit(): void {
    if (!this.eligibility?.eligible) return;
    this.submitting = true;
    this.problem = null;
    this.api.create({ policyNumber: this.policyNumber.trim(), details: this.details, documents: this.documents },
      this.idempotencyKey).subscribe({
      next: claim => this.router.navigate(['/claims', claim.id]),
      error: e => { this.submitting = false; this.problem = toProblem(e); },
    });
  }

  private blankDetails(): ClaimDetailsInput {
    return { claimantName: '', claimantEmail: '', lossDate: '', lossCause: 'FIRE', lossDescription: '',
      lossLocation: '', claimedAmount: 0, currency: '' };
  }
}
