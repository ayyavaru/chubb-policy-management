import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'claims' },
  { path: 'policies', loadComponent: () => import('./features/policies/policies.component').then(m => m.PoliciesComponent) },
  { path: 'claims', loadComponent: () => import('./features/claims/claim-list.component').then(m => m.ClaimListComponent) },
  { path: 'claims/new', loadComponent: () => import('./features/claims/claim-create.component').then(m => m.ClaimCreateComponent) },
  { path: 'claims/:id', loadComponent: () => import('./features/claims/claim-detail.component').then(m => m.ClaimDetailComponent) },
  { path: '**', redirectTo: 'claims' },
];
