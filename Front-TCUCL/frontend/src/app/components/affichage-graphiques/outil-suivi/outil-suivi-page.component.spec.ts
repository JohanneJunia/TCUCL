import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { OutilSuiviPageComponent } from './outil-suivi-page.component';
import { OutilSuiviService, OutilSuiviResponse } from '../../../services/outil-suivi.service';
import { SyntheseEgesService, SyntheseEgesResult, SyntheseConsolidee } from '../../../services/synthese-eges.service';
import { UserService } from '../../../services/user.service';
import { AuthService } from '../../../services/auth.service';
import { ParamService } from '../../params/params.service';

/**
 * Ticket 30 — Un utilisateur ne voit que les données de son établissement.
 * Ces tests vérifient que le front ne demande jamais les données d'un autre établissement ;
 * le refus par l'API (403) se teste côté backend.
 */
describe('OutilSuiviPageComponent — cloisonnement des établissements (ticket 30)', () => {
  const ENTITE_A = 7;
  const ENTITE_B = 3;
  let fixture: ComponentFixture<OutilSuiviPageComponent>;
  let component: OutilSuiviPageComponent;
  let suivi: jasmine.SpyObj<OutilSuiviService>;
  let synthese: jasmine.SpyObj<SyntheseEgesService>;
  let params: jasmine.SpyObj<ParamService>;

  const reponseSuivi: OutilSuiviResponse = { real: null, mock: null, warnings: [], issuesByYear: {} };
  const reponseSynthese = { bilanCarboneTotalGlobal: 12, bilanCarboneTotalScope: 12, energieGlobal: 12 } as SyntheseEgesResult;

  async function creer(superAdmin: boolean, queryParams: Record<string, string> = {}) {
    suivi = jasmine.createSpyObj<OutilSuiviService>('OutilSuiviService', ['loadAll']);
    suivi.loadAll.and.returnValue(of(reponseSuivi));
    synthese = jasmine.createSpyObj<SyntheseEgesService>('SyntheseEgesService', ['getSynthese', 'getSyntheseConsolidee']);
    synthese.getSynthese.and.returnValue(of(reponseSynthese));
    synthese.getSyntheseConsolidee.and.returnValue(of({
      annee: 2026,
      nombreEntites: 2,
      effectifTotalConsolide: 100,
      bilanCarboneTotalConsolide: 12,
      totalParPoste: reponseSynthese,
      entites: []
    } as SyntheseConsolidee));
    params = jasmine.createSpyObj<ParamService>('ParamService', ['getAllEntiteNomId']);
    params.getAllEntiteNomId.and.returnValue(of([
      { id: ENTITE_B, nom: 'Etablissement B' },
      { id: ENTITE_A, nom: 'Etablissement A' },
      { id: 98, nom: 'Entité SUPERADMIN' },
      { id: 99, nom: 'global_default' },
    ]));

    await TestBed.configureTestingModule({
      imports: [OutilSuiviPageComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(queryParams) } } },
        { provide: OutilSuiviService, useValue: suivi },
        { provide: SyntheseEgesService, useValue: synthese },
        { provide: ParamService, useValue: params },
        { provide: AuthService, useValue: { getToken: () => 'jeton' } },
        {
          provide: UserService,
          // Le superadmin de test n'est rattaché à aucun établissement (entiteId = 0)
          useValue: {
            isSuperAdmin: () => superAdmin,
            entite: () => (superAdmin ? '' : 'Etablissement A'),
            entiteId: () => (superAdmin ? 0 : ENTITE_A),
          },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(OutilSuiviPageComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  const entitesDemandees = (spy: jasmine.Spy) => spy.calls.allArgs().map(args => args[0]);

  describe('administrateur de l’établissement A', () => {
    beforeEach(async () => creer(false));

    it('ne demande le suivi que pour son établissement', () => {
      expect(suivi.loadAll).toHaveBeenCalled();
      entitesDemandees(suivi.loadAll).forEach(id => expect(id).toBe(ENTITE_A));
    });

    it('ne demande la synthèse que pour son établissement', () => {
      expect(synthese.getSynthese).toHaveBeenCalled();
      entitesDemandees(synthese.getSynthese).forEach(id => expect(id).toBe(ENTITE_A));
    });

    it('ne charge pas la liste des établissements', () => {
      expect(params.getAllEntiteNomId).not.toHaveBeenCalled();
    });

    it('affiche son établissement en lecture seule, sans liste de choix', () => {
      expect(fixture.nativeElement.querySelector('select#entiteId')).toBeNull();
      expect(fixture.nativeElement.textContent).toContain('Etablissement A');
    });

    it('affiche les scopes historiques sans confondre zéro et valeur absente', () => {
      synthese.getSynthese.and.returnValue(of({
        ...reponseSynthese,
        bilanHistorique: true,
        bilanCarboneTotalGlobal: 3384.48,
        bilanCarboneTotalScope: 2669.48,
        emissionDirecteCombustion: 0,
        emissionIndirecteConsoElec: 82.33,
        emissionDirecteHorsEnergie: null,
        surfaceTotaleBatiments: 9772,
        consoEnergieFinaleParM2: 503.99,
        avertissementsCalcul: ['Écart de 715 tCO₂e']
      }));
      component.activeTab = 'synthese';
      component.fetchSynthese();
      fixture.detectChanges();
      expect(component.scopes[0].value).toBe(0);
      expect(component.scopes[2].value).toBeNull();
      expect(component.scopes[5].value).toBe(82.33);
      expect(component.scopesTotal).toBe(2669.48);
      expect(component.surfaceTotaleBatiments).toBe(9772);
      const tables = fixture.nativeElement.querySelectorAll('.indicator-table');
      expect(tables[1].textContent).toContain('—');
      expect(tables[1].textContent).toContain('2669.48');
      expect(fixture.nativeElement.querySelector('button[title="Télécharger le Bilan BEGES au format PDF"]').disabled).toBeTrue();
    });

    it('sépare le total réconcilié de la ventilation historique', () => {
      synthese.getSynthese.and.returnValue(of({
        ...reponseSynthese,
        sourceBilan: 'RECONCILIE',
        bilanHistorique: true,
        bilanCarboneTotalGlobal: 3386.9836,
        bilanCarboneTotalScope: null,
        calculComplet: true,
        referenceHistorique: {
          ...reponseSynthese,
          bilanHistorique: true,
          bilanCarboneTotalScope: 2669.4836,
          emissionDirecteCombustion: 0,
          emissionDirecteHorsEnergie: null,
          dechet: 24.607517
        },
        limitesBilan: ['Scopes distincts du bilan actif']
      }));
      component.activeTab = 'synthese';
      component.fetchSynthese();
      fixture.detectChanges();
      expect(component.total).toBe(3386.9836);
      expect(component.scopesTotal).toBe(2669.4836);
      expect(component.ecartScopesReference).toBeCloseTo(717.5, 3);
      expect(component.scopes[0].value).toBe(0);
      expect(component.scopes[2].value).toBeNull();
      expect(fixture.nativeElement.textContent).toContain('Total carbone réconcilié');
      expect(fixture.nativeElement.textContent).toContain('SCOPES HISTORIQUES DE RÉFÉRENCE');
      expect(fixture.nativeElement.textContent).not.toContain('Bilan incomplet — résultats provisoires');
    });

    it('affiche une ventilation indicative ajustée et conserve la valeur historique', () => {
      synthese.getSynthese.and.returnValue(of({
        ...reponseSynthese,
        sourceBilan: 'RECONCILIE',
        bilanHistorique: true,
        bilanCarboneTotalGlobal: 3386.9836,
        totalScopeAjuste: 3386.9836,
        dechetScopeAjuste: 27.107517,
        surfaceTotaleBatiments: 9772,
        bilanCarboneTotalParM2: 346.60,
        referenceHistorique: {
          ...reponseSynthese,
          bilanHistorique: true,
          bilanCarboneTotalScope: 3384.4836,
          dechet: 24.607517
        }
      }));
      component.activeTab = 'synthese';
      component.fetchSynthese();
      fixture.detectChanges();
      expect(component.scopesAjustes).toBeTrue();
      expect(component.ecartScopesReference).toBeCloseTo(0, 3);
      expect(component.scopes.find(s => s.label === 'Déchets')?.value).toBe(27.107517);
      expect(component.referenceHistorique?.dechet).toBe(24.607517);
      expect(component.surfaceTotaleBatiments).toBe(9772);
      expect(fixture.nativeElement.textContent).toContain('SCOPES HISTORIQUES AJUSTÉS (INDICATIFS)');
    });

    it('affiche les scopes ajustés aux secteurs recalculés à la place de la référence du classeur', () => {
      synthese.getSynthese.and.returnValue(of({
        ...reponseSynthese,
        sourceBilan: 'RECONCILIE',
        bilanHistorique: true,
        bilanCarboneTotalGlobal: 1017,
        referenceHistorique: { ...reponseSynthese, bilanHistorique: true, bilanCarboneTotalScope: 1000, immobilisationBien: 400 },
        scopesAjustes: { ...reponseSynthese, bilanHistorique: true, bilanCarboneTotalScope: 1017, immobilisationBien: 410 }
      }));
      component.activeTab = 'synthese';
      component.fetchSynthese();
      fixture.detectChanges();
      expect(component.scopesSecteurs).toBeTrue();
      expect(component.scopesAjustes).toBeFalse();
      expect(component.scopesTotal).toBe(1017);
      expect(component.ecartScopesReference).toBeCloseTo(0, 3);
      expect(component.scopes.find(s => s.label === 'Immobilisations de biens')?.value).toBe(410);
      expect(fixture.nativeElement.textContent).toContain('SCOPES AJUSTÉS AUX SECTEURS RECALCULÉS (INDICATIFS)');
      expect(fixture.nativeElement.textContent).toContain('Total des scopes ajustés (indicatif)');
    });

    it('sélectionne uniquement les années comparables au chargement', () => {
      suivi.loadAll.and.returnValue(of({
        real:{years:[2019,2025,2030],objectif:[null,null,null],realise:[null,750.83,null],
          postes:['Énergie'],postesObjectifParAn:{},postesRealiseParAn:{2019:[null],2025:[94],2030:[null]},
          indicateursParAn:{},globalTotals:[null,3386.98,null]},
        mock:null,etatsParAn:{2019:'SANS_DONNEES',2025:'EXPLOITABLE',2030:'SANS_DONNEES'}
      }));
      (component as any).loadAllFromService();
      expect(component.compareYears).toEqual([2025]);
      component.toggleCompareYear(2030);
      expect(component.compareYears).toEqual([2025]);
    });

    it('l’onglet Synthèse reste sur son établissement', () => {
      component.activeTab = 'synthese';
      fixture.detectChanges();
      synthese.getSynthese.calls.reset();

      component.onSyntheseYearChange(component.syntheseYears[1].value);

      expect(synthese.getSynthese).toHaveBeenCalledOnceWith(ENTITE_A, component.syntheseYears[1].value);
    });
  });

  describe('superadmin', () => {
    beforeEach(async () => creer(true));

    it('charge la liste des établissements avec l’option globale, sans global_default ni SUPERADMIN', () => {
      expect(params.getAllEntiteNomId).toHaveBeenCalled();
      expect(component.entites.map(e => e.nom)).toEqual([
        'Toutes les entités (global)',
        'Etablissement B',
        'Etablissement A'
      ]);
    });

    it('affiche la liste de choix et sélectionne la vue globale par défaut', () => {
      expect(fixture.nativeElement.querySelector('select#entiteId')).not.toBeNull();
      expect(component.selectedEntiteId).toBe(0);
      expect(suivi.loadAll).toHaveBeenCalledWith(0);
    });

    it('recharge le suivi et la synthèse de l’établissement choisi', () => {
      suivi.loadAll.calls.reset();
      synthese.getSynthese.calls.reset();

      component.onEntiteChange(ENTITE_A);

      expect(suivi.loadAll).toHaveBeenCalledOnceWith(ENTITE_A);
      entitesDemandees(synthese.getSynthese).forEach(id => expect(id).toBe(ENTITE_A));
      expect(component.entiteName).toBe('Etablissement A');
    });
  });

  describe('lien direct vers la synthèse', () => {
    it('ouvre l’onglet Synthèse EGES quand l’adresse le demande', async () => {
      await creer(false, { onglet: 'synthese' });
      expect(component.activeTab).toBe('synthese');
    });

    it('ouvre la trajectoire par défaut', async () => {
      await creer(false);
      expect(component.activeTab).toBe('trajectoire');
    });
  });
});
