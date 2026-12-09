import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ApiEndpoints } from '../../../services/api-endpoints';
import { AuthService } from '../../../services/auth.service';
import { FacteursAnnuelsComponent } from './facteurs-annuels.component';

describe('FacteursAnnuelsComponent', () => {
  let fixture: ComponentFixture<FacteursAnnuelsComponent>;
  let component: FacteursAnnuelsComponent;
  let http: HttpTestingController;
  const url = ApiEndpoints.Utilisateur.importerFichier();

  const etat = (annee: number, nombreFacteurs = 0) => ({
    annee, nombreFacteurs, fichier: null, anneeEffective: nombreFacteurs ? annee : null
  });

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [FacteursAnnuelsComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { getToken: () => 'test' } }
      ]
    });
    fixture = TestBed.createComponent(FacteursAnnuelsComponent);
    component = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(url + '/' + component.annee).flush(etat(component.annee!));
  });

  afterEach(() => http.verify());

  it('efface le fichier sélectionné et ignore les réponses obsolètes en changeant d’année', () => {
    const input = component.fichierInput.nativeElement;
    const transfert = new DataTransfer();
    transfert.items.add(new File(['test'], '2024.xlsx'));
    input.files = transfert.files;
    input.dispatchEvent(new Event('change'));
    expect(component.fichier?.name).toBe('2024.xlsx');

    component.changerAnnee(2024);
    const ancienne = http.expectOne(url + '/2024');
    component.changerAnnee(2025);
    http.expectOne(url + '/2025').flush(etat(2025));
    ancienne.flush(etat(2024, 12));

    expect(component.fichier).toBeUndefined();
    expect(input.value).toBe('');
    expect(component.etat?.annee).toBe(2025);
    expect(component.etat?.nombreFacteurs).toBe(0);
  });

  it('demande un aperçu puis confirme exactement le fichier et l’année affichés', () => {
    component.changerAnnee(2024);
    http.expectOne(url + '/2024').flush(etat(2024, 2));
    const fichier = new File(['test'], 'correction.xlsx');
    component.choisirFichier({ target: { files: [fichier] } } as unknown as Event);
    spyOn(component.dialogue.nativeElement, 'showModal').and.stub();

    component.previsualiser();
    const apercu = http.expectOne(url + '/apercu');
    expect(apercu.request.body.get('annee')).toBe('2024');
    apercu.flush({
      etat: etat(2024, 2), nomFichier: fichier.name, empreinte: 'abc',
      nombreFacteurs: 2, ajouts: 1, modifications: 0, suppressions: 1, differences: []
    });
    expect(component.dialogue.nativeElement.showModal).toHaveBeenCalled();

    component.confirmer();
    const requete = http.expectOne(url + '/confirmer');
    expect(requete.request.body.get('annee')).toBe('2024');
    expect(requete.request.body.get('empreinte')).toBe('abc');
    expect(requete.request.body.get('file')).toBe(fichier);
    requete.flush(etat(2024, 2));
    expect(component.fichier).toBeUndefined();
    expect(component.apercu).toBeUndefined();
    expect(component.message).toContain('2024 enregistré');
  });
});
