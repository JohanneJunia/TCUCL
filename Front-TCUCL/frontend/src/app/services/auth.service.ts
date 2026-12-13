import {Injectable, signal} from '@angular/core';
import { Router } from '@angular/router';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Observable, of } from 'rxjs';
import { tap, catchError, map } from 'rxjs/operators';
import {ApiEndpoints} from './api-endpoints';

export interface UserInfo {
  id: number;
  nom: string;
  prenom: string;
  email: string;
  estAdmin: boolean;
  superAdmin: boolean;
  entiteNom: string;
  entiteId: number;
}

@Injectable({
  providedIn: 'root'
})
export class AuthService {
  isAuthenticated = signal(false);
  userInfo = signal<UserInfo | null>(null);
  /** Motif du dernier échec de connexion, affiché par la page de connexion. */
  erreurConnexion = signal<{ motif: 'identifiants' | 'trop-de-tentatives' | 'serveur'; attenteSecondes?: number } | null>(null);

  constructor(private router: Router, private http: HttpClient) {
    this.restoreSession();
  }

  private restoreSession(): void {
    const token = this.getToken();
    const storedUser = localStorage.getItem('user_info');
    if (!token && !storedUser) return;
    if (!token || this.isTokenExpired(token) || !storedUser) {
      this.clearSession();
      return;
    }
    try {
      const user = JSON.parse(storedUser) as UserInfo;
      if (!user || typeof user.email !== 'string' || !Number.isInteger(user.id)
          || !Number.isInteger(user.entiteId) || typeof user.superAdmin !== 'boolean'
          || typeof user.estAdmin !== 'boolean') {
        this.clearSession();
        return;
      }
      this.userInfo.set(user);
      this.isAuthenticated.set(true);
    } catch {
      this.clearSession();
    }
  }

  /** Contrôle local de forme et de durée seulement ; la signature est validée par le serveur. */
  isTokenExpired(token: string): boolean {
    try {
      const parts = token.split('.');
      if (parts.length !== 3 || parts.some(p => !/^[A-Za-z0-9_-]+$/.test(p))) return true;
      const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
      const payload = JSON.parse(atob(base64.padEnd(Math.ceil(base64.length / 4) * 4, '=')));
      return typeof payload.exp !== 'number' || !Number.isFinite(payload.exp)
        || Date.now() >= payload.exp * 1000;
    } catch {
      return true;
    }
  }

  clearSession(): void {
    this.isAuthenticated.set(false);
    this.userInfo.set(null);
    localStorage.removeItem('auth_token');
    localStorage.removeItem('user_info');
  }

  login(email: string, password: string): Observable<boolean> {
    const loginData = { email: email, mdp: password };

    return this.http
      .post<{ jeton: string; user: UserInfo }>(
        ApiEndpoints.auth.connexion(),
        loginData
      )
      .pipe(
        tap(response => {
          this.erreurConnexion.set(null);
          localStorage.setItem('auth_token', response.jeton);
          localStorage.setItem('user_info', JSON.stringify(response.user));
          this.userInfo.set(response.user);
          this.isAuthenticated.set(true);
        }),
        map(() => true),
        catchError(error => {
          console.error('Erreur login', error);
          this.clearSession();
          this.erreurConnexion.set(AuthService.motifEchec(error));
          return of(false);
        })
      );
  }

  static motifEchec(error: unknown): { motif: 'identifiants' | 'trop-de-tentatives' | 'serveur'; attenteSecondes?: number } {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 429) {
        const attente = Number.parseInt(error.headers?.get('Retry-After') ?? '', 10);
        return { motif: 'trop-de-tentatives', attenteSecondes: Number.isFinite(attente) && attente > 0 ? attente : undefined };
      }
      if (error.status === 0 || error.status >= 500) return { motif: 'serveur' };
    }
    return { motif: 'identifiants' };
  }

  logout(): void {
    this.clearSession();
    this.router.navigate(['/login']);
  }

  requestPasswordReset(email: string): Observable<boolean> {
    return this.http
      .post(ApiEndpoints.auth.forgotPassword(), { email }, { responseType: 'text' })
      .pipe(
        map(() => true)
      );
  }

  confirmPasswordReset(token: string, newPassword: string): Observable<boolean> {
    return this.http
      .post(ApiEndpoints.auth.resetPassword(), { token, newPassword }, { responseType: 'text' })
      .pipe(
        map(() => true)
      );
  }

  getUserInfo(): any {
    return this.userInfo;
  }

  getToken(): string | null {
    return localStorage.getItem('auth_token');
  }
}
