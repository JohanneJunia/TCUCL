import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { Injector, inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { AuthService } from '../services/auth.service';

/** Routes d'authentification : une 401 y signifie « identifiants refusés », pas « session expirée ». */
const ROUTES_AUTH = /\/auth\/(connexion|forgot-password|reset-password|change-mdp-premiere-connexion)(\?|$)/;

/**
 * Jeton expiré, révoqué ou signé avec une ancienne clé : le serveur répond 401.
 * On ferme la session et on renvoie vers la connexion, au lieu de laisser la page
 * échouer sans rien dire.
 */
export const sessionExpireeInterceptor: HttpInterceptorFn = (req, next) => {
  // AuthService dépend de HttpClient : il est résolu à la demande pour éviter une dépendance circulaire.
  const injector = inject(Injector);
  return next(req).pipe(
    catchError((err: unknown) => {
      if (err instanceof HttpErrorResponse && err.status === 401 && !ROUTES_AUTH.test(req.url)) {
        injector.get(AuthService).clearSession();
        const router = injector.get(Router);
        if (!router.url.startsWith('/login')) {
          void router.navigate(['/login'], { queryParams: { session: 'expiree', retour: router.url } });
        }
      }
      return throwError(() => err);
    }),
  );
};
