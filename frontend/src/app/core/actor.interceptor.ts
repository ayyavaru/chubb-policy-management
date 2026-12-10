import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { API_BASE_URL } from './api.config';
import { PersonaService } from './persona.service';

/** Adds the caller identity headers to every claims API call. */
export const actorInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(`${API_BASE_URL}/claims`)) {
    return next(req);
  }
  const persona = inject(PersonaService).current();
  return next(req.clone({
    setHeaders: { 'X-User-Id': persona.userId, 'X-User-Roles': persona.roles.join(',') },
  }));
};
