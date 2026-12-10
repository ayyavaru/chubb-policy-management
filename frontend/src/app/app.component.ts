import { Component, inject } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { PERSONAS, PersonaService } from './core/persona.service';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  template: `
    <div class="shell">
      <div class="topbar">
        <div class="brand">CHUBB <span>●</span></div>
        <nav class="nav" aria-label="Main">
          <a routerLink="/claims" routerLinkActive="active">Claims</a>
          <a routerLink="/policies" routerLinkActive="active">Policies</a>
        </nav>
        <label class="persona">
          Acting as
          <select [value]="persona.current().userId" (change)="switchPersona($event)" aria-label="Acting as">
            @for (p of personas; track p.userId) {
              <option [value]="p.userId">{{ p.name }}</option>
            }
          </select>
        </label>
      </div>
      <router-outlet />
    </div>
  `,
})
export class AppComponent {
  readonly persona = inject(PersonaService);
  readonly personas = PERSONAS;
  private readonly router = inject(Router);

  switchPersona(event: Event): void {
    this.persona.select((event.target as HTMLSelectElement).value);
    // Re-run the current route so queues and available actions reflect the new role.
    const url = this.router.url;
    this.router.navigateByUrl('/', { skipLocationChange: true }).then(() => this.router.navigateByUrl(url));
  }
}
