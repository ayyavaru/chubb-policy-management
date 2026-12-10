import { CommonModule } from '@angular/common';
import { Component, Input, OnInit, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { PersonaService } from '../../core/persona.service';
import { ApiProblem, toProblem } from '../../core/problem';
import {
  Claim, ClaimAction, ClaimHistoryEntry, DocumentInput, STAGES, WorkflowDefinition, WorkflowStage,
} from '../../models/claim.model';
import { ClaimService } from '../../services/claim.service';
import { codeLabel, stageLabel, statusLabel } from './claim-labels';
import { DocumentPickerComponent } from './document-picker.component';

type Panel = 'COMPLETE_STAGE' | 'RETURN_FOR_REWORK' | 'REJECT' | 'RESUBMIT' | 'WITHDRAW' | 'REOPEN';

@Component({
  selector: 'app-claim-detail',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, DocumentPickerComponent],
  templateUrl: './claim-detail.component.html',
})
export class ClaimDetailComponent implements OnInit {
  /** Bound from the :id route parameter. */
  @Input() id!: string;

  private readonly api = inject(ClaimService);
  readonly persona = inject(PersonaService);
  readonly stages = STAGES;
  readonly stageLabel = stageLabel;
  readonly statusLabel = statusLabel;
  readonly label = codeLabel;

  claim: Claim | null = null;
  history: ClaimHistoryEntry[] = [];
  workflow: WorkflowDefinition | null = null;
  panel: Panel | null = null;
  busy = false;
  problem: ApiProblem | null = null;
  notice = '';

  // form model — one object, reset whenever the claim or panel changes
  form = this.blankForm();

  ngOnInit(): void {
    this.api.workflow().subscribe({ next: w => (this.workflow = w) });
    this.reload();
  }

  reload(): void {
    this.api.get(this.id).subscribe({
      next: c => this.setClaim(c),
      error: e => (this.problem = toProblem(e)),
    });
    this.api.history(this.id).subscribe({ next: h => (this.history = [...h].reverse()) });
  }

  // ------------------------------------------------------------------ view helpers

  get actions(): Panel[] {
    return (this.claim?.availableActions ?? []).filter((a): a is Panel => a !== 'SUBMIT');
  }

  actionLabel(a: ClaimAction): string {
    if (a !== 'COMPLETE_STAGE' || !this.claim) {
      return ({ RETURN_FOR_REWORK: 'Return for rework', REJECT: 'Reject', RESUBMIT: 'Resubmit',
        WITHDRAW: 'Withdraw', REOPEN: 'Reopen (appeal)', SUBMIT: 'Submit', COMPLETE_STAGE: 'Complete' } as Record<ClaimAction, string>)[a];
    }
    return ({ DOCUMENT_VERIFICATION: 'Verify documents', ASSESSMENT: 'Complete assessment', APPROVAL: 'Approve',
      SETTLEMENT: 'Record settlement', REGISTRATION: 'Complete' } as Record<WorkflowStage, string>)[this.claim.currentStage];
  }

  stepClass(stage: WorkflowStage): string {
    const c = this.claim;
    if (!c) return 'step';
    const idx = STAGES.indexOf(stage);
    const cur = STAGES.indexOf(c.currentStage);
    if (c.status === 'SETTLED') return 'step done';
    if (idx < cur) return 'step done';
    if (idx > cur) return 'step';
    if (c.status === 'REJECTED' || c.status === 'WITHDRAWN') return 'step closed-bad';
    return c.status === 'REWORK_REQUIRED' ? 'step rework' : 'step current';
  }

  get closedStepClass(): string {
    if (!this.claim) return 'step';
    return this.claim.status === 'SETTLED' ? 'step done'
      : this.claim.status === 'REJECTED' || this.claim.status === 'WITHDRAWN' ? 'step closed-bad' : 'step';
  }

  get exceedsAuthority(): boolean {
    return !!this.workflow && this.form.amount > this.workflow.approvalAuthorityLimit
      && !this.persona.current().roles.includes('CLAIMS_MANAGER');
  }

  // ------------------------------------------------------------------ actions

  openPanel(p: Panel): void {
    this.panel = this.panel === p ? null : p;
    this.problem = null;
    this.form = this.blankForm();
  }

  submitPanel(): void {
    const c = this.claim;
    if (!c || !this.panel) return;
    const v = c.version;
    const f = this.form;
    let call: Observable<Claim>;
    switch (this.panel) {
      case 'COMPLETE_STAGE':
        switch (c.currentStage) {
          case 'DOCUMENT_VERIFICATION': call = this.api.verifyDocuments(c.id, v, f.comment); break;
          case 'ASSESSMENT': call = this.api.assess(c.id, v, f.amount, f.coverageConfirmed, f.comment); break;
          case 'APPROVAL': call = this.api.approve(c.id, v, f.amount, f.comment); break;
          case 'SETTLEMENT': call = this.api.settle(c.id, v, f.amount, f.paymentReference, f.paymentDate || null, f.comment); break;
          default: return;
        }
        break;
      case 'RETURN_FOR_REWORK': call = this.api.rework(c.id, v, f.targetStage, f.reason, f.comment); break;
      case 'REJECT': call = this.api.reject(c.id, v, f.reason, f.comment); break;
      case 'RESUBMIT': {
        const details = f.editDetails ? {
          claimantName: c.claimantName, claimantEmail: c.claimantEmail ?? null, lossDate: c.lossDate,
          lossCause: c.lossCause, lossDescription: f.lossDescription, lossLocation: c.lossLocation ?? null,
          claimedAmount: f.amount, currency: c.currency,
        } : null;
        call = this.api.resubmit(c.id, v, details, f.documents, f.comment);
        break;
      }
      case 'WITHDRAW': call = this.api.withdraw(c.id, v, f.comment); break;
      case 'REOPEN': call = this.api.reopen(c.id, v, f.comment); break;
    }
    const done = this.actionLabel(this.panel);
    this.busy = true;
    this.problem = null;
    call.subscribe({
      next: updated => {
        this.busy = false;
        this.panel = null;
        this.notice = `${done} — claim is now ${statusLabel(updated.status).toLowerCase()}`;
        setTimeout(() => (this.notice = ''), 3500);
        this.setClaim(updated);
        this.api.history(updated.id).subscribe({ next: h => (this.history = [...h].reverse()) });
      },
      error: e => {
        this.busy = false;
        this.problem = toProblem(e);
        if (this.problem.code === 'STALE_VERSION') this.reload();
      },
    });
  }

  onDocuments(docs: DocumentInput[]): void {
    this.form.documents = docs;
  }

  private setClaim(c: Claim): void {
    this.claim = c;
    this.form = this.blankForm();
  }

  private blankForm() {
    const c = this.claim;
    const amount = !c ? 0
      : c.currentStage === 'ASSESSMENT' ? (c.assessedAmount ?? c.claimedAmount)
      : c.currentStage === 'APPROVAL' ? (c.assessedAmount ?? 0)
      : c.currentStage === 'SETTLEMENT' ? (c.approvedAmount ?? 0)
      : c.claimedAmount;
    return {
      comment: '',
      amount,
      coverageConfirmed: false,
      paymentReference: '',
      paymentDate: '',
      targetStage: (c?.reworkTargets?.[0] ?? 'REGISTRATION') as WorkflowStage,
      reason: '',
      editDetails: false,
      lossDescription: c?.lossDescription ?? '',
      documents: [] as DocumentInput[],
    };
  }
}
