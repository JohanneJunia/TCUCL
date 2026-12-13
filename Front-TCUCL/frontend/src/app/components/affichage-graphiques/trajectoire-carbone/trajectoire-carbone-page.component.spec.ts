import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { NotificationService } from '../../../services/notification.service';
import { TrajectoireCarbonePageComponent } from './trajectoire-carbone-page.component';
import { TrajectoireService } from '../../../services/trajectoire.service';
import { UserService } from '../../../services/user.service';
import { AuthService } from '../../../services/auth.service';
import { ParamService } from '../../params/params.service';
import { Trajectoire } from '../../../models/trajectoire.model';

/**
 * Ticket 28 — Un utilisateur qui n'est pas superadmin ne peut pas modifier les paramètres
 * de la trajectoire. Ces tests couvrent l'interface ; le refus côté API se teste au backend.
 */
describe('TrajectoireCarbonePageComponent — droits de modification (ticket 28)', () => {
  const ENTITE_UTILISATEUR = 7;
  let fixture: ComponentFixture<TrajectoireCarbonePageComponent>;
  let component: TrajectoireCarbonePageComponent;
  let trajectoire: jasmine.SpyObj<TrajectoireService>;
  let params: jasmine.SpyObj<ParamService>;

  const trajectoireEnBase: Trajectoire = {
    entiteId: ENTITE_UTILISATEUR, referenceYear: 2019, targetYear: 2030, targetPercentage: 32, lockGlobal: false, postesReglages: [],
  };

  async function creer(superAdmin: boolean, admin = false) {
    trajectoire = jasmine.createSpyObj<TrajectoireService>('TrajectoireService', ['get', 'getPostesDefaults', 'upsert', 'propagateGlobal']);
    trajectoire.get.and.returnValue(of({ real: trajectoireEnBase, mock: null, warnings: [] }));
    trajectoire.getPostesDefaults.and.returnValue(of([
      { id: 'energie', nom: 'Énergie', emissionsReference: 100, emissionsReferenceParUsager: 200, effectifTotal: 500, reductionBasePct: 30 },
      { id: 'batiments', nom: 'Bâtiments', emissionsReference: 50, emissionsReferenceParUsager: 100, effectifTotal: 500, reductionBasePct: 40 },
    ]));
    trajectoire.upsert.and.callFake((_id: number, dto: Trajectoire) => of(dto));
    trajectoire.propagateGlobal.and.returnValue(of(void 0));

    params = jasmine.createSpyObj<ParamService>('ParamService', ['getAllEntiteNomId']);
    params.getAllEntiteNomId.and.returnValue(of([{ id: 3, nom: 'Etablissement B' }]));

    await TestBed.configureTestingModule({
      imports: [TrajectoireCarbonePageComponent],
      providers: [
        provideRouter([]),
        { provide: TrajectoireService, useValue: trajectoire },
        { provide: ParamService, useValue: params },
        { provide: AuthService, useValue: { getToken: () => 'jeton' } },
        {
          provide: UserService,
          useValue: {
            isSuperAdmin: () => superAdmin,
            isAdmin: () => admin && !superAdmin,
            entite: () => 'Etablissement A',
            entiteId: () => ENTITE_UTILISATEUR
          },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(TrajectoireCarbonePageComponent);
    component = fixture.componentInstance;
    // Pas de graphique Chart.js dans les tests
    spyOn<any>(component, 'initChartIfPossible').and.returnValue(Promise.resolve());
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  describe('utilisateur standard (non admin)', () => {
    beforeEach(async () => creer(false, false));

    it('est en consultation seule', () => {
      expect(component.canEdit).toBeFalse();
      expect(fixture.nativeElement.textContent).toContain('Consultation (lecture seule)');
    });

    it('ne charge que la trajectoire de son propre établissement', () => {
      expect(trajectoire.get).toHaveBeenCalledWith(ENTITE_UTILISATEUR);
      expect(params.getAllEntiteNomId).not.toHaveBeenCalled();
      expect(fixture.nativeElement.querySelector('#entiteSelect')).toBeNull();
    });

    it('voit les années et le curseur global désactivés', () => {
      const champs: NodeListOf<HTMLInputElement | HTMLSelectElement> =
        fixture.nativeElement.querySelectorAll('.filters select, .filters input[type="range"]');
      expect(champs.length).toBe(3);
      champs.forEach(champ => expect(champ.disabled).withContext(champ.outerHTML).toBeTrue());
    });

    it('voit les curseurs des postes et la réinitialisation désactivés', async () => {
      component.toggleAdvancedMode();
      fixture.detectChanges();
      await fixture.whenStable();
      fixture.detectChanges();

      const curseurs: NodeListOf<HTMLInputElement> = fixture.nativeElement.querySelectorAll('.advanced-grid input[type="range"]');
      expect(curseurs.length).toBe(2);
      curseurs.forEach(c => expect(c.disabled).toBeTrue());

      const verrou: HTMLInputElement = fixture.nativeElement.querySelector('.lock-toggle input');
      expect(verrou.disabled).toBeTrue();
    });

    it('ne modifie pas l’objectif et n’envoie rien au backend, même si la méthode est appelée', () => {
      const avant = component.reduction;

      component.onReductionInput({ target: { value: '90' } } as unknown as Event);
      component.onStartYearSelect(2020);
      component.onEndYearSelect(2040);
      component.onPosteReductionChange('energie');
      component.resetPostes();
      component.saveSettings();
      component.propagateGlobal();

      expect(component.reduction).toBe(avant);
      expect(component.startYear).toBe(2019);
      expect(component.endYear).toBe(2030);
      expect(trajectoire.upsert).not.toHaveBeenCalled();
      expect(trajectoire.propagateGlobal).not.toHaveBeenCalled();
    });
  });

  describe('superadmin', () => {
    beforeEach(async () => creer(true));

    it('peut modifier, et charge par défaut la trajectoire globale (entité 0)', () => {
      expect(component.canEdit).toBeTrue();
      expect(trajectoire.get).toHaveBeenCalledWith(0);
      expect(params.getAllEntiteNomId).toHaveBeenCalled();
    });

    it('enregistre l’objectif global pour l’entité sélectionnée', () => {
      component.onReductionInput({ target: { value: '45' } } as unknown as Event);

      expect(component.reduction).toBe(45);
      expect(trajectoire.upsert).toHaveBeenCalledWith(0, jasmine.objectContaining({ entiteId: 0, targetPercentage: 45 }));
    });

    it('enregistre pour l’établissement choisi, et pas pour un autre', () => {
      component.onEntiteChange(3);
      trajectoire.upsert.calls.reset();

      component.onReductionInput({ target: { value: '50' } } as unknown as Event);

      expect(trajectoire.upsert).toHaveBeenCalledOnceWith(3, jasmine.objectContaining({ entiteId: 3, targetPercentage: 50 }));
    });

    it('prévient l’utilisateur quand l’enregistrement échoue', () => {
      trajectoire.upsert.and.returnValue(throwError(() => new HttpErrorResponse({ status: 500 })));

      component.onReductionInput({ target: { value: '55' } } as unknown as Event);

      expect(TestBed.inject(NotificationService).messages().map(m => m.texte).join(' '))
        .toContain('Enregistrement de la trajectoire');
    });

    it('n’écrit plus les réglages dans le navigateur', () => {
      const ecriture = spyOn(localStorage, 'setItem').and.callThrough();
      component.onReductionInput({ target: { value: '40' } } as unknown as Event);
      expect(ecriture).not.toHaveBeenCalledWith('trajectoire_carbone_settings_v1', jasmine.any(String));
    });
  });

  describe('administrateur d’établissement (admin d’entité)', () => {
    beforeEach(async () => creer(false, true));

    it('peut modifier uniquement la trajectoire de son propre établissement', () => {
      expect(component.canEdit).toBeTrue();
      expect(trajectoire.get).toHaveBeenCalledWith(ENTITE_UTILISATEUR);
      expect(params.getAllEntiteNomId).not.toHaveBeenCalled();
      expect(fixture.nativeElement.querySelector('#entiteSelect')).toBeNull();
      expect(fixture.nativeElement.textContent).not.toContain('Consultation');
    });

    it('enregistre les modifications pour son entité et ne peut pas propager au global', () => {
      component.onReductionInput({ target: { value: '42' } } as unknown as Event);

      expect(component.reduction).toBe(42);
      expect(trajectoire.upsert).toHaveBeenCalledOnceWith(
        ENTITE_UTILISATEUR,
        jasmine.objectContaining({ entiteId: ENTITE_UTILISATEUR, targetPercentage: 42 })
      );

      component.propagateGlobal();
      expect(trajectoire.propagateGlobal).not.toHaveBeenCalled();
    });
  });

  describe('affichage absolue / relative (par usager)', () => {
    beforeEach(async () => creer(false));

    it('affiche les valeurs absolues et le total par défaut', () => {
      expect(component.isRelativeMode).toBeFalse();
      expect(component.unitLabel).toBe('tCO₂e');
      expect(component.tableRows[0].values[0]).toBe(100);
      expect(component.tableRows[1].values[0]).toBe(50);
      expect(component.totalRow.values[0]).toBe(150);
    });

    it('bascule en valeur relative par usager (postes et total)', () => {
      component.setDisplayMode('relative');
      fixture.detectChanges();

      expect(component.isRelativeMode).toBeTrue();
      expect(component.unitLabel).toBe('kgCO₂e/usager');
      expect(component.tableRows[0].values[0]).toBe(200);
      expect(component.tableRows[1].values[0]).toBe(100);
      expect(component.totalRow.values[0]).toBe(300);
    });

    it('reste en absolue avec avertissement si les effectifs ne sont pas renseignés', () => {
      trajectoire.getPostesDefaults.and.returnValue(of([
        { id: 'energie', nom: 'Énergie', emissionsReference: 100, emissionsReferenceParUsager: null, effectifTotal: 0, reductionBasePct: 30 },
      ]));
      component.ngOnInit();
      component.setDisplayMode('relative');
      fixture.detectChanges();

      expect(component.hasRelativeData).toBeFalse();
      expect(component.isRelativeMode).toBeFalse();
      expect(component.tableRows[0].values[0]).toBe(100);
      expect(fixture.nativeElement.textContent).toContain('Affichage relatif indisponible');
    });

    it('permet le mode relatif avec les données factices même sans effectifs réels', () => {
      trajectoire.getPostesDefaults.and.returnValue(of([
        { id: 'energie', nom: 'Énergie', emissionsReference: 100, emissionsReferenceParUsager: null, effectifTotal: null, reductionBasePct: 30 },
      ]));
      component.ngOnInit();
      component.onToggleMock(true);
      component.setDisplayMode('relative');
      fixture.detectChanges();

      expect(component.hasRelativeData).toBeTrue();
      expect(component.isRelativeMode).toBeTrue();
      expect(component.tableRows[0].values[0]).toBe(20); // (100 * 1000) / 5000
    });
  });

  describe('curseur de baisse globale', () => {
    beforeEach(async () => creer(true));

    it('met à jour le tableau et le total même lorsque lockGlobal est désactivé', () => {
      component.lockGlobal = false;
      component.onReductionInput({ target: { value: '60' } } as unknown as Event);

      expect(component.overallDropBetweenPct).toBe(-60);
      expect(component.totalRow.dropBetweenPct).toBe(-60);
    });
  });

  describe('verrouillage individuel des postes', () => {
    beforeEach(async () => creer(true));

    it('laisse un poste verrouillé inchangé et rééquilibre les autres postes non verrouillés', () => {
      trajectoire.getPostesDefaults.and.returnValue(of([
        { id: 'energie', nom: 'Énergie', emissionsReference: 100, emissionsReferenceParUsager: 200, effectifTotal: 500, reductionBasePct: 30 },
        { id: 'batiments', nom: 'Bâtiments', emissionsReference: 100, emissionsReferenceParUsager: 200, effectifTotal: 500, reductionBasePct: 30 },
        { id: 'numerique', nom: 'Numérique', emissionsReference: 100, emissionsReferenceParUsager: 200, effectifTotal: 500, reductionBasePct: 30 },
      ]));
      component.ngOnInit();
      component.reduction = 30;
      component.lockGlobal = true;
      component.togglePosteLock('energie');

      // On monte batiments à 50% -> numerique doit descendre à 10% (energie reste à 30%)
      const batiments = component.postes.find(p => p.id === 'batiments')!;
      batiments.reductionBasePct = 50;
      component.onPosteReductionChange('batiments');

      expect(component.postes.find(p => p.id === 'energie')!.reductionBasePct).toBe(30);
      expect(batiments.reductionBasePct).toBe(50);
      expect(component.postes.find(p => p.id === 'numerique')!.reductionBasePct).toBeCloseTo(10, 2);
    });

    it('borne le mouvement d’un poste quand les autres postes verrouillés limitent la marge de manœuvre', () => {
      trajectoire.getPostesDefaults.and.returnValue(of([
        { id: 'energie', nom: 'Énergie', emissionsReference: 100, emissionsReferenceParUsager: 200, effectifTotal: 500, reductionBasePct: 30 },
        { id: 'batiments', nom: 'Bâtiments', emissionsReference: 100, emissionsReferenceParUsager: 200, effectifTotal: 500, reductionBasePct: 30 },
        { id: 'numerique', nom: 'Numérique', emissionsReference: 100, emissionsReferenceParUsager: 200, effectifTotal: 500, reductionBasePct: 30 },
      ]));
      component.ngOnInit();
      component.reduction = 30;
      component.lockGlobal = true;
      component.togglePosteLock('energie'); // energie bloqué à 30% -> batiments + numerique doivent totaliser 60%

      // batiments essaie d'aller à 80% (> max faisable de 60% car numerique >= 0%)
      const batiments = component.postes.find(p => p.id === 'batiments')!;
      batiments.reductionBasePct = 80;
      component.onPosteReductionChange('batiments');

      expect(component.postes.find(p => p.id === 'energie')!.reductionBasePct).toBe(30);
      expect(batiments.reductionBasePct).toBeCloseTo(60, 2);
      expect(component.postes.find(p => p.id === 'numerique')!.reductionBasePct).toBeCloseTo(0, 2);
    });
  });
});
