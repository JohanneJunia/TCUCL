import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { DashboardComponent } from './dashboard.component';
import { SyntheseEgesService, SyntheseConsolidee, SyntheseEgesResult, avertissementsSynthese, valeurCalculable } from '../../services/synthese-eges.service';
import { UserService } from '../../services/user.service';
import { ParamService } from '../params/params.service';
import { AuthService } from '../../services/auth.service';
import { OngletService } from '../header-saisie-donnees/onglet.service';

const makeSynthese = (overrides: Partial<SyntheseEgesResult> = {}): SyntheseEgesResult => ({
  emissionFugitivesGlobal: 0,
  energieGlobal: 0,
  mobiliteDomicileTravailGlobal: 0,
  autreMobiliteFrGlobal: 0,
  mobiliteInternationalGlobal: 0,
  batimentParkingGlobal: 0,
  numeriqueGlobal: 0,
  autreImmobilisationGlobal: 0,
  achatGlobal: 0,
  dechetGlobal: 0,
  bilanCarboneTotalGlobal: 0,
  effectifTotal: 0,
  ...overrides
});

describe('Diagnostic de synthèse EGES', () => {
  it('conserve les avertissements et distingue zéro d’une valeur non finie', () => {
    const bilan = makeSynthese({ calculComplet: false, avertissementsCalcul: ['Énergie : facteur absent'] });
    expect(avertissementsSynthese(bilan)).toEqual(['Énergie : facteur absent']);
    expect(valeurCalculable(12)).toBe(12);
    expect(valeurCalculable(Infinity)).toBe(0);
    expect(avertissementsSynthese(makeSynthese({ energieGlobal: NaN })).length).toBe(1);
    expect(avertissementsSynthese(makeSynthese({ energieGlobal: 0 }))).toEqual([]);
  });
});

describe('DashboardComponent', () => {
  let component: DashboardComponent;
  let fixture: ComponentFixture<DashboardComponent>;

  const mockConsolide: SyntheseConsolidee = {
    annee: 2026,
    nombreEntites: 2,
    effectifTotalConsolide: 300,
    bilanCarboneTotalConsolide: 900,
    totalParPoste: makeSynthese({ energieGlobal: 300, achatGlobal: 600, bilanCarboneTotalGlobal: 900, effectifTotal: 300 }),
    entites: [
      {
        entiteId: 1,
        entiteNom: 'Entité A',
        entiteType: 'UNIVERSITE',
        synthese: makeSynthese({ energieGlobal: 100, achatGlobal: 200, bilanCarboneTotalGlobal: 300, effectifTotal: 100 })
      },
      {
        entiteId: 2,
        entiteNom: 'Entité B',
        entiteType: 'ECOLE',
        synthese: makeSynthese({ energieGlobal: 200, achatGlobal: 400, bilanCarboneTotalGlobal: 600, effectifTotal: 200 })
      }
    ]
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [DashboardComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    // Sans utilisateur connecté, le composant journalise une erreur attendue
    spyOn(console, 'error');
    fixture = TestBed.createComponent(DashboardComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  describe('sélection des entités dans la vue globale consolidée (SuperAdmin)', () => {
    beforeEach(async () => {
      TestBed.resetTestingModule();
      const syntheseSpy = jasmine.createSpyObj<SyntheseEgesService>('SyntheseEgesService', ['getSyntheseConsolidee', 'getSynthese']);
      syntheseSpy.getSyntheseConsolidee.and.returnValue(of(mockConsolide));

      await TestBed.configureTestingModule({
        imports: [DashboardComponent],
        providers: [
          provideHttpClient(),
          provideHttpClientTesting(),
          provideRouter([]),
          { provide: SyntheseEgesService, useValue: syntheseSpy },
          {
            provide: UserService,
            useValue: {
              isSuperAdmin: () => true,
              isAdmin: () => false,
              entiteId: () => 0,
              entite: () => ''
            }
          }
        ]
      }).compileComponents();

      fixture = TestBed.createComponent(DashboardComponent);
      component = fixture.componentInstance;
      spyOn(component, 'renderConsolideChart').and.returnValue(Promise.resolve());
      fixture.detectChanges();
    });

    it('sélectionne toutes les entités par défaut et calcule les totaux consolidés', () => {
      expect(component.consolideData?.nombreEntites).toBe(2);
      expect(component.consolideData?.effectifTotalConsolide).toBe(300);
      expect(component.consolideData?.bilanCarboneTotalConsolide).toBe(900);
      expect(component.getGlobalRelatif()).toBe(3);
    });

    it('met à jour les KPIs, secteurs et tableau quand on décoche une entité', () => {
      component.toggleConsolideEntite(2);
      fixture.detectChanges();

      expect(component.consolideData?.nombreEntites).toBe(1);
      expect(component.consolideData?.effectifTotalConsolide).toBe(100);
      expect(component.consolideData?.bilanCarboneTotalConsolide).toBe(300);
      expect(component.consolideData?.entites.map(e => e.entiteId)).toEqual([1]);
      expect(component.consolideSectors.find(s => s.label === 'Energie')?.value).toBe(100);
      expect(component.consolideSectors.find(s => s.label === 'Achats')?.value).toBe(200);
      expect(component.getGlobalRelatif()).toBe(3);
    });

    it('permet de tout désélectionner puis de tout resélectionner', () => {
      component.deselectAllConsolideEntites();
      expect(component.consolideData?.nombreEntites).toBe(0);
      expect(component.consolideData?.bilanCarboneTotalConsolide).toBe(0);
      expect(component.consolideData?.effectifTotalConsolide).toBe(0);
      expect(component.getGlobalRelatif()).toBe(0);

      component.selectAllConsolideEntites();
      expect(component.consolideData?.nombreEntites).toBe(2);
      expect(component.consolideData?.bilanCarboneTotalConsolide).toBe(900);
    });
  });

  describe('saisie des données pour SuperAdmin', () => {
    it('charge les entités réelles (hors SUPERADMIN/GLOBAL_DEFAULT) et permet d’en changer pour la saisie', async () => {
      TestBed.resetTestingModule();
      const syntheseSpy = jasmine.createSpyObj<SyntheseEgesService>('SyntheseEgesService', ['getSyntheseConsolidee', 'getSynthese']);
      syntheseSpy.getSyntheseConsolidee.and.returnValue(of(mockConsolide));
      syntheseSpy.getSynthese.and.returnValue(of(makeSynthese({ energieGlobal: 50 })));

      const paramSpy = jasmine.createSpyObj<ParamService>('ParamService', ['getAllEntiteNomId']);
      paramSpy.getAllEntiteNomId.and.returnValue(of([
        { id: 99, nom: 'Entité SUPERADMIN' },
        { id: 100, nom: 'GLOBAL_DEFAULT' },
        { id: 1, nom: 'Entité A' },
        { id: 2, nom: 'Entité B' }
      ]));

      const ongletSpy = jasmine.createSpyObj<OngletService>('OngletService', [
        'getSelectedEntiteId',
        'setSelectedEntiteId',
        'getOngletIds',
        'getOngletStatuses',
        'getStatutsParEntiteEtAnnee'
      ]);
      ongletSpy.getSelectedEntiteId.and.returnValue(null);
      ongletSpy.getOngletIds.and.returnValue(of({ generalOnglet: 10 }));
      ongletSpy.getOngletStatuses.and.returnValue(of({ generalOnglet: true }));

      await TestBed.configureTestingModule({
        imports: [DashboardComponent],
        providers: [
          provideHttpClient(),
          provideHttpClientTesting(),
          provideRouter([]),
          { provide: SyntheseEgesService, useValue: syntheseSpy },
          { provide: ParamService, useValue: paramSpy },
          { provide: OngletService, useValue: ongletSpy },
          {
            provide: AuthService,
            useValue: {
              getToken: () => 'jwt',
              getUserInfo: () => () => ({ superAdmin: true, entiteId: 99, entiteNom: 'Entité SUPERADMIN' })
            }
          },
          {
            provide: UserService,
            useValue: {
              isSuperAdmin: () => true,
              isAdmin: () => false,
              entiteId: () => 99,
              entite: () => 'Entité SUPERADMIN'
            }
          }
        ]
      }).compileComponents();

      fixture = TestBed.createComponent(DashboardComponent);
      component = fixture.componentInstance;
      spyOn(component, 'renderConsolideChart').and.returnValue(Promise.resolve());
      fixture.detectChanges();

      expect(component.superAdminEntites.map(e => e.id)).toEqual([1, 2]);
      expect(component.entiteId).toBe(1);
      expect(component.establishmentName).toBe('Entité A');
      expect(ongletSpy.setSelectedEntiteId).toHaveBeenCalledWith(1);

      component.onSuperAdminSaisieEntiteChange(2);
      expect(component.entiteId).toBe(2);
      expect(component.establishmentName).toBe('Entité B');
      expect(ongletSpy.setSelectedEntiteId).toHaveBeenCalledWith(2);
      expect(ongletSpy.getOngletIds).toHaveBeenCalledWith(2, component.selectedYear);
    });
  });
});
