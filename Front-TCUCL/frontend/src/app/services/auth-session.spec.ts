import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { AuthService, UserInfo } from './auth.service';

describe('AuthService — restauration locale de session (S13)', () => {
  const utilisateur: UserInfo = {
    id: 10, nom: 'Test', prenom: 'Recette', email: 'recette@example.invalid',
    estAdmin: true, superAdmin: false, entiteNom: 'Recette', entiteId: 2
  };
  function jeton(exp: number): string {
    const payload = btoa(JSON.stringify({exp})).replace(/=/g, '').replace(/\+/g, '-').replace(/\//g, '_');
    return 'eyJhbGciOiJIUzI1NiJ9.' + payload + '.signature-test';
  }
  beforeEach(() => {
    localStorage.removeItem('auth_token');
    localStorage.removeItem('user_info');
    TestBed.configureTestingModule({providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()]});
  });
  afterEach(() => TestBed.inject(AuthService).clearSession());

  it('restaure un jeton non expiré et le profil associé', () => {
    localStorage.setItem('auth_token', jeton(Date.now() / 1000 + 3600));
    localStorage.setItem('user_info', JSON.stringify(utilisateur));
    const auth = TestBed.inject(AuthService);
    expect(auth.isAuthenticated()).toBeTrue();
    expect(auth.userInfo()).toEqual(utilisateur);
  });
  it('rejette un jeton expiré, incomplet ou sans expiration', () => {
    const auth = TestBed.inject(AuthService);
    expect(auth.isTokenExpired(jeton(Date.now()/1000 - 1))).toBeTrue();
    expect(auth.isTokenExpired('invalide')).toBeTrue();
    expect(auth.isTokenExpired('a.e30.b')).toBeTrue();
  });
  it('efface une session dont le profil JSON est invalide', () => {
    localStorage.setItem('auth_token', jeton(Date.now() / 1000 + 3600));
    localStorage.setItem('user_info', '{');
    const auth = TestBed.inject(AuthService);
    expect(auth.isAuthenticated()).toBeFalse();
    expect(auth.userInfo()).toBeNull();
    expect(auth.getToken()).toBeNull();
  });
});
