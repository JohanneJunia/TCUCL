import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { facteursManquantsInterceptor } from './facteurs-manquants.interceptor';
import {
  ENTETE_FACTEURS_MANQUANTS,
  ENTETE_FACTEURS_MANQUANTS_DETAIL,
  FacteursManquantsService,
} from '../services/facteurs-manquants.service';

describe('facteursManquantsInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let releve: FacteursManquantsService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([facteursManquantsInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
    releve = TestBed.inject(FacteursManquantsService);
  });

  afterEach(() => backend.verify());

  it('relève les facteurs absents signalés sur un résultat d\'onglet', () => {
    http.get('/api/energieOnglet/7/resultat').subscribe();
    backend.expectOne('/api/energieOnglet/7/resultat').flush({}, {
      headers: {
        [ENTETE_FACTEURS_MANQUANTS]: '2',
        [ENTETE_FACTEURS_MANQUANTS_DETAIL]: 'ENERGIE%20%2F%20Gaz%20(2024);ENERGIE%20%2F%20%C3%89lectricit%C3%A9%20(2024)',
      },
    });
    expect(releve.nombre()).toBe(2);
    expect(releve.detail()).toEqual(['ENERGIE / Gaz (2024)', 'ENERGIE / Électricité (2024)']);
  });

  it('efface le relevé quand un nouveau résultat est complet', () => {
    releve.enregistrer('3', null);
    http.get('/api/dechetOnglet/4/resultat').subscribe();
    backend.expectOne('/api/dechetOnglet/4/resultat').flush({});
    expect(releve.nombre()).toBe(0);
  });

  it('ignore le résultat tardif de l’année précédente', () => {
    http.get('/api/energieOnglet/7/resultat?annee=2024').subscribe();
    const ancien = backend.expectOne('/api/energieOnglet/7/resultat?annee=2024');

    http.get('/api/energieOnglet/8/resultat?annee=2025').subscribe();
    backend.expectOne('/api/energieOnglet/8/resultat?annee=2025').flush({});
    ancien.flush({}, { headers: { [ENTETE_FACTEURS_MANQUANTS]: '3' } });

    expect(releve.nombre()).toBe(0);
  });

  it('ignore les autres requêtes, y compris la synthèse', () => {
    releve.enregistrer('1', null);
    http.get('/api/synthese-eges/1?annee=2024').subscribe();
    backend.expectOne('/api/synthese-eges/1?annee=2024').flush({}, { headers: { [ENTETE_FACTEURS_MANQUANTS]: '5' } });
    expect(releve.nombre()).toBe(1);
  });
});
