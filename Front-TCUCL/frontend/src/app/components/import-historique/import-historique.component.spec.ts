import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ImportHistoriqueComponent } from './import-historique.component';
import { ApiEndpoints } from '../../services/api-endpoints';
import { AuthService } from '../../services/auth.service';

describe('ImportHistoriqueComponent — suppression', () => {
  let fixture: ComponentFixture<ImportHistoriqueComponent>;
  let component: ImportHistoriqueComponent;
  let http: HttpTestingController;
  let dialogue: jasmine.SpyObj<HTMLDialogElement>;
  const url = ApiEndpoints.historiques(2);
  const apercu = {
    annee: 2025, etablissement: 'Faculté Test', revision: 'revision-1',
    journalDisponible: true, champs: [], lignes: []
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ImportHistoriqueComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { getToken: () => 'test' } }
      ]
    });
    fixture = TestBed.createComponent(ImportHistoriqueComponent);
    component = fixture.componentInstance;
    component.entiteId = 2;
    http = TestBed.inject(HttpTestingController);
    dialogue = jasmine.createSpyObj<HTMLDialogElement>('dialogue', ['showModal', 'close']);
    fixture.detectChanges();
    http.expectOne(url).flush([2025, 2024]);
  });

  afterEach(() => http.verify());

  it('supprime seulement l’archive choisie après confirmation et actualise la liste', () => {
    const actualiser = spyOn(component.bilanModifie, 'emit');
    component.ouvrirSuppression(2025, dialogue);
    expect(dialogue.showModal).toHaveBeenCalled();
    http.expectOne(url + '/2025/suppression').flush(apercu);
    expect(component.annulerDonnees).toBeFalse();
    component.confirmerSuppression(dialogue);
    const req = http.expectOne(r => r.url === url + '/2025' && r.method === 'DELETE');
    expect(req.request.params.get('annulerDonnees')).toBe('false');
    expect(req.request.params.get('revision')).toBe('revision-1');
    req.flush(null, { status: 204, statusText: 'No Content' });
    expect(component.annees).toEqual([2024]);
    expect(dialogue.close).toHaveBeenCalled();
    expect(actualiser).toHaveBeenCalled();
  });

  it('interdit la restauration d’un import ancien ou conflictuel', () => {
    component.ouvrirSuppression(2025, dialogue);
    http.expectOne(url + '/2025/suppression').flush({...apercu, journalDisponible: false});
    component.annulerDonnees = true;
    component.confirmerSuppression(dialogue);
    http.expectNone(r => r.method === 'DELETE');
    component.ouvrirSuppression(2025, dialogue);
    http.expectOne(url + '/2025/suppression').flush({
      ...apercu, champs: [{ modification: {source: 'EAU', avant: 12, apres: 40},
        actuelle: 50, conflit: true, motif: 'Valeur modifiée' }]
    });
    component.annulerDonnees = true;
    component.confirmerSuppression(dialogue);
    http.expectNone(r => r.method === 'DELETE');
  });

  it('préserve la liste et invalide l’aperçu lorsque le backend détecte un conflit', () => {
    component.ouvrirSuppression(2025, dialogue);
    http.expectOne(url + '/2025/suppression').flush(apercu);
    component.annulerDonnees = true;
    component.confirmerSuppression(dialogue);
    const req = http.expectOne(r => r.url === url + '/2025' && r.method === 'DELETE');
    expect(req.request.params.get('annulerDonnees')).toBe('true');
    req.flush('Valeur modifiée', {status: 409, statusText: 'Conflict'});
    expect(component.annees).toEqual([2025, 2024]);
    expect(component.suppression).toBeUndefined();
    expect(component.erreurSuppression).toContain('Valeur modifiée');
    expect(dialogue.close).not.toHaveBeenCalled();
  });
});
