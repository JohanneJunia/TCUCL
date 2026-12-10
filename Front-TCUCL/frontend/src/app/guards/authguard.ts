import { CanActivateFn, Router } from '@angular/router';
import { inject } from '@angular/core';
import { AuthService } from '../services/auth.service';

export const authGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);
  const token = authService.getToken();
  if (token && !authService.isTokenExpired(token) && authService.isAuthenticated() && authService.userInfo()) {
    return true;
  }
  authService.clearSession();
  return router.createUrlTree(['/login']);
};
