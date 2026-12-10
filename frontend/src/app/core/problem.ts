import { HttpErrorResponse } from '@angular/common/http';

export interface ApiProblem {
  status: number;
  code: string;
  detail: string;
  violations?: { code: string; severity: string; message: string }[];
  fieldErrors?: Record<string, string>;
}

/** Normalises RFC 7807 problem responses (and network failures) into something a template can show. */
export function toProblem(err: unknown): ApiProblem {
  if (err instanceof HttpErrorResponse) {
    if (err.status === 0) {
      return { status: 0, code: 'NETWORK', detail: 'Cannot reach the backend. Start PostgreSQL and the Spring Boot API, then retry.' };
    }
    const body = (err.error ?? {}) as Partial<ApiProblem>;
    return {
      status: err.status,
      code: body.code ?? 'HTTP_' + err.status,
      detail: body.detail ?? err.message,
      violations: body.violations,
      fieldErrors: body.fieldErrors,
    };
  }
  return { status: -1, code: 'UNKNOWN', detail: String(err) };
}
