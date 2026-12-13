import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { sessionExpireeInterceptor } from './session-expiree.interceptor';
import { AuthService } from '../services/auth.service';

describe('sessionExpireeInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let router: Router;
  let auth: AuthService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpireeInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    auth = TestBed.inject(AuthService);
    spyOn(router, 'navigate').and.resolveTo(true);
    spyOnProperty(router, 'url', 'get').and.returnValue('/achats/12');
    spyOn(auth, 'clearSession').and.callThrough();
  });

  afterEach(() => backend.verify());

  it('ferme la session et renvoie vers la connexion sur une 401', () => {
    let erreur: unknown;
    http.patch('/api/achatOnglet/12', {}).subscribe({ error: e => erreur = e });
    backend.expectOne('/api/achatOnglet/12').flush('Authentification invalide ou expirée.', { status: 401, statusText: 'Unauthorized' });
    expect(auth.clearSession).toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith(['/login'], { queryParams: { session: 'expiree', retour: '/achats/12' } });
    expect(erreur).toBeDefined();
  });

  it('laisse la page de connexion gérer un refus d\'identifiants', () => {
    http.post('/api/auth/connexion', {}).subscribe({ error: () => {} });
    backend.expectOne('/api/auth/connexion').flush('', { status: 401, statusText: 'Unauthorized' });
    expect(router.navigate).not.toHaveBeenCalled();
    expect(auth.clearSession).not.toHaveBeenCalled();
  });

  it('ne déconnecte pas sur un simple refus de droits (403)', () => {
    http.get('/api/entite/3').subscribe({ error: () => {} });
    backend.expectOne('/api/entite/3').flush('', { status: 403, statusText: 'Forbidden' });
    expect(router.navigate).not.toHaveBeenCalled();
  });
});
