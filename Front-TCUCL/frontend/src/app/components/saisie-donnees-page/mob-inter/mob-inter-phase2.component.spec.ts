import { HttpClient, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { ApiEndpoints } from '../../../services/api-endpoints';
import { AuthService } from '../../../services/auth.service';
import { MobiliteInternationaleSaisieDonneesPageComponent } from './mob-inter-saisie-donnees-page.component';

describe('Mobilité internationale (ticket 17)', () => {
  const id = '12';
  let component: MobiliteInternationaleSaisieDonneesPageComponent;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [MobiliteInternationaleSaisieDonneesPageComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { getToken: () => 'jeton-test' } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id }) } } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(MobiliteInternationaleSaisieDonneesPageComponent);
    // Le composant doit utiliser le client HTTP du TestBed, jamais un backend réel.
    expect(fixture.debugElement.injector.get(HttpClient)).toBe(TestBed.inject(HttpClient));
    component = fixture.componentInstance;
    component.selectedFile = new File(['classeur de test'], 'mobilite.xlsx');
    spyOn(window, 'alert');
  });

  afterEach(() => http.verify());

  it('recharge la saisie et le calcul après le succès de l’import', () => {
    component.importerFichier();
    const requete = http.expectOne({ method: 'POST', url: ApiEndpoints.mobInternationaleOnglet.import(id) });
    expect(requete.request.responseType).toBe('text');
    expect(requete.request.headers.get('Authorization')).toBe('Bearer jeton-test');
    expect(requete.request.body instanceof FormData).toBeTrue();
    expect((requete.request.body as FormData).get('rajouter')).toBe('false');
    expect(((requete.request.body as FormData).get('file') as File).name).toBe('mobilite.xlsx');
    requete.flush('1 ligne(s) importée(s).');

    http.expectOne({ method: 'GET', url: ApiEndpoints.mobInternationaleOnglet.getById(id) }).flush({
      voyageVersUneDestinationMobInternationale: [{
        nomPays: 'BELGIQUE', formationContinueAvion: 3, formationContinueTrain: 7,
      }],
    });
    http.expectOne({ method: 'GET', url: ApiEndpoints.mobInternationaleOnglet.resultats(id) }).flush({
      emissionGesFormationContinueEurope: 2,
    });

    expect(component.onglet.voyages[0].formationContinueAvion).toBe(3);
    expect(component.onglet.voyages[0].formationContinueTrain).toBe(7);
    expect(component.totalEmissions).toBe(2);
  });

  it('ne recharge pas les données quand l’import est rejeté', () => {
    component.importerFichier();
    http.expectOne(ApiEndpoints.mobInternationaleOnglet.import(id))
      .flush('Aucune ligne importable', { status: 400, statusText: 'Bad Request' });

    expect(window.alert).toHaveBeenCalledWith('Aucune ligne importable');
    http.expectNone(ApiEndpoints.mobInternationaleOnglet.getById(id));
    http.expectNone(ApiEndpoints.mobInternationaleOnglet.resultats(id));
  });
});
