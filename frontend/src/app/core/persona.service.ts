import { Injectable, signal } from '@angular/core';
import { ClaimRole } from '../models/claim.model';

export interface Persona {
  userId: string;
  name: string;
  roles: ClaimRole[];
}

/**
 * Local stand-in for single sign-on: lets one browser act as each workflow role.
 * Production builds take the identity from the IdP token instead.
 */
export const PERSONAS: Persona[] = [
  { userId: 'ivy.initiator', name: 'Ivy — Claim initiator', roles: ['CLAIM_INITIATOR'] },
  { userId: 'dev.verifier', name: 'Dev — Document verifier', roles: ['DOCUMENT_VERIFIER'] },
  { userId: 'asha.assessor', name: 'Asha — Claims assessor', roles: ['CLAIMS_ASSESSOR'] },
  { userId: 'arun.approver', name: 'Arun — Claims approver', roles: ['CLAIMS_APPROVER'] },
  { userId: 'mei.manager', name: 'Mei — Claims manager', roles: ['CLAIMS_MANAGER'] },
  { userId: 'fin.officer', name: 'Farah — Finance officer', roles: ['FINANCE_OFFICER'] },
];

const STORAGE_KEY = 'chubb.persona';

@Injectable({ providedIn: 'root' })
export class PersonaService {
  readonly current = signal<Persona>(this.restore());

  select(userId: string): void {
    const persona = PERSONAS.find(p => p.userId === userId) ?? PERSONAS[0];
    this.current.set(persona);
    try { localStorage.setItem(STORAGE_KEY, persona.userId); } catch { /* storage unavailable */ }
  }

  private restore(): Persona {
    try {
      const saved = localStorage.getItem(STORAGE_KEY);
      return PERSONAS.find(p => p.userId === saved) ?? PERSONAS[0];
    } catch {
      return PERSONAS[0];
    }
  }
}
