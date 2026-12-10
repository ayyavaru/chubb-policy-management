import { ClaimStatus, STAGE_LABELS, WorkflowStage } from '../../models/claim.model';

export function statusLabel(status: ClaimStatus | string): string {
  return status.replace(/_/g, ' ').toLowerCase().replace(/^\w/, c => c.toUpperCase());
}

export function stageLabel(stage: WorkflowStage | string | undefined | null): string {
  return stage ? (STAGE_LABELS as Record<string, string>)[stage] ?? stage : '—';
}

export function codeLabel(code: string | undefined | null): string {
  return code ? code.replace(/_/g, ' ').toLowerCase().replace(/^\w/, c => c.toUpperCase()) : '';
}
