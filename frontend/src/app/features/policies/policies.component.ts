import { CommonModule } from '@angular/common';
import { Component, OnInit, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { toProblem } from '../../core/problem';
import { Policy, PolicySummary } from '../../models/policy.model';
import { PolicyService } from '../../services/policy.service';

@Component({
  selector: 'app-policies',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './policies.component.html',
})
export class PoliciesComponent implements OnInit {
  private readonly api = inject(PolicyService);

  policies: Policy[] = [];
  summary: PolicySummary | null = null;
  selected = new Set<string>();
  search = '';
  status = '';
  lob = '';
  page = 0;
  readonly size = 20;
  total = 0;
  totalPages = 0;
  sortBy = 'policyNumber';
  sortDirection: 'asc' | 'desc' = 'asc';
  loading = false;
  busy = false;
  error = '';
  notice = '';

  get allSelected(): boolean {
    return this.policies.length > 0 && this.policies.every(p => this.selected.has(p.id));
  }

  ngOnInit(): void {
    this.loadSummary();
    this.load();
  }

  load(page = this.page): void {
    this.loading = true;
    this.error = '';
    this.page = page;
    this.api.list({
      search: this.search, status: this.status, lineOfBusiness: this.lob, page,
      size: this.size, sortBy: this.sortBy, sortDirection: this.sortDirection,
    }).subscribe({
      next: r => { this.policies = r.content; this.total = r.totalElements; this.totalPages = r.totalPages; this.loading = false; },
      error: e => { this.loading = false; this.error = toProblem(e).detail; },
    });
  }

  toggle(id: string, e: Event): void {
    (e.target as HTMLInputElement).checked ? this.selected.add(id) : this.selected.delete(id);
  }

  toggleAll(e: Event): void {
    const checked = (e.target as HTMLInputElement).checked;
    this.policies.forEach(p => (checked ? this.selected.add(p.id) : this.selected.delete(p.id)));
  }

  flagSelected(): void {
    const ids = [...this.selected];
    if (!ids.length) return;
    this.busy = true;
    this.api.flag(ids).subscribe({
      next: r => {
        this.notice = r.message;
        this.selected.clear();
        this.busy = false;
        this.load();
        this.loadSummary();
        setTimeout(() => (this.notice = ''), 3000);
      },
      error: e => { this.busy = false; this.error = toProblem(e).detail; },
    });
  }

  changeSort(field: string): void {
    if (this.sortBy === field) {
      this.sortDirection = this.sortDirection === 'asc' ? 'desc' : 'asc';
    } else {
      this.sortBy = field;
      this.sortDirection = 'asc';
    }
    this.load(0);
  }

  clearFilters(): void {
    this.search = '';
    this.status = '';
    this.lob = '';
    this.load(0);
  }

  private loadSummary(): void {
    this.api.summary().subscribe({ next: s => (this.summary = s), error: e => (this.error = toProblem(e).detail) });
  }
}
