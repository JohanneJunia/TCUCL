import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { GeneralSaisieDonneesPageComponent } from './general-saisie-donnees-page.component';
import { AuthService } from '../../../services/auth.service';
import { NotificationService } from '../../../services/notification.service';
describe('GeneralSaisieDonneesPageComponent', () => {
  let backend: HttpTestingController;
  let notifications: NotificationService;
  beforeEach(async () => {
    const parametres = convertToParamMap({ id: '5' });
    await TestBed.configureTestingModule({
      imports: [GeneralSaisieDonneesPageComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(parametres), snapshot: { paramMap: parametres } } },
      ],
    }).compileComponents();
    spyOn(TestBed.inject(AuthService), 'getToken').and.returnValue('jeton');
    backend = TestBed.inject(HttpTestingController);
    notifications = TestBed.inject(NotificationService);
  });

  afterEach(() => backend.verify());

  function creerEtCharger() {
    const fixture = TestBed.createComponent(GeneralSaisieDonneesPageComponent);
    fixture.detectChanges();
    backend.expectOne(r => r.method === 'GET' && r.url.endsWith('/5'))
      .flush({ nbSalarie: 900, nbEtudiant: 11000, estTermine: false });
    return fixture.componentInstance;
  }

  it('charge les effectifs de l\'onglet', () => {
    const composant = creerEtCharger();
    expect(composant.items).toEqual({ nombreSalaries: 900, nombreEtudiants: 11000 });
  });

  it('prévient l\'utilisateur quand l\'enregistrement échoue', () => {
    const composant = creerEtCharger();
    composant.items.nombreEtudiants = 12000;
    composant.updateConso();
    backend.expectOne(r => r.method === 'PATCH' && r.url.endsWith('/5'))
      .flush('Effectif invalide.', { status: 400, statusText: 'Bad Request' });
    expect(notifications.messages().map(m => m.texte))
      .toContain('Enregistrement des données générales : Effectif invalide.');
  });
});
