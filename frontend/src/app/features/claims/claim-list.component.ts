import { CommonModule } from '@angular/common';
import { Component, OnInit, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { PersonaService } from '../../core/persona.service';
import { toProblem } from '../../core/problem';
import { ClaimsSummary, ClaimSummary, STAGES } from '../../models/claim.model';
import { ClaimService } from '../../services/claim.service';
import { stageLabel, statusLabel } from './claim-labels';

@Component({
  selector: 'app-claim-list',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink],
  templateUrl: './claim-list.component.html',
})
export class ClaimListComponent implements OnInit {
  private readonly api = inject(ClaimService);
  private readonly router = inject(Router);
  readonly persona = inject(PersonaService);

  readonly stages = STAGES;
  readonly statuses = ['PENDING_DOCUMENT_VERIFICATION', 'PENDING_ASSESSMENT', 'PENDING_APPROVAL',
    'PENDING_SETTLEMENT', 'REWORK_REQUIRED', 'SETTLED', 'REJECTED', 'WITHDRAWN'];
  readonly statusLabel = statusLabel;
  readonly stageLabel = stageLabel;

  claims: ClaimSummary[] = [];
  summary: ClaimsSummary | null = null;
  myQueue = true;
  search = '';
  status = '';
  stage = '';
  page = 0;
  readonly size = 20;
  total = 0;
  totalPages = 0;
  loading = false;
  error = '';

  get canRegister(): boolean {
    return this.persona.current().roles.includes('CLAIM_INITIATOR');
  }

  get reworkTotal(): number {
    return this.summary ? this.summary.countsByStatus['REWORK_REQUIRED'] ?? 0 : 0;
  }

  ngOnInit(): void {
    this.api.summary().subscribe({ next: s => (this.summary = s), error: e => (this.error = toProblem(e).detail) });
    this.load();
  }

  load(page = this.page): void {
    this.loading = true;
    this.error = '';
    this.page = page;
    this.api.list({ search: this.search, status: this.status, stage: this.stage, myQueue: this.myQueue, page, size: this.size })
      .subscribe({
        next: r => { this.claims = r.content; this.total = r.totalElements; this.totalPages = r.totalPages; this.loading = false; },
        error: e => { this.loading = false; this.error = toProblem(e).detail; },
      });
  }

  open(c: ClaimSummary): void {
    this.router.navigate(['/claims', c.id]);
  }

  clear(): void {
    this.search = '';
    this.status = '';
    this.stage = '';
    this.load(0);
  }
}
