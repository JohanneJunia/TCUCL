import {Component, ElementRef, inject, Input, OnDestroy, OnInit, ViewChild} from '@angular/core';
import { ImportHistoriqueComponent } from '../import-historique/import-historique.component';
import { Router } from '@angular/router';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { OngletStatusService } from '../../services/onglet-status.service';
import { OngletService } from '../header-saisie-donnees/onglet.service';
import { AnneeService } from '../../services/annee.service';
import { AuthService } from '../../services/auth.service';
import { ONGLET_KEYS } from '../../constants/onglet-keys';
import { MatIcon } from '@angular/material/icon';
import { BilanParSecteurComponent } from '../bilan-par-secteur/bilan-par-secteur.component';
import { SyntheseEgesService, SyntheseConsolidee, EntiteSyntheseItem, SyntheseEgesResult, valeurCalculable, avertissementsSynthese, libelleTotalBilan } from '../../services/synthese-eges.service';
import { AvertissementsCalculComponent } from '../avertissements-calcul.component';
import { UserService } from '../../services/user.service';
import { ParamService } from '../params/params.service';


const extractRoute = (url: string): string =>
  url.split('/').slice(3).join('/').replace(/\/$/, '');

type YearRange = { label: string; value: number };

@Component({
  selector: 'app-dashboard',
  standalone: true,
  templateUrl: './dashboard.component.html',
  styleUrls: ['./dashboard.component.scss'],
  imports: [AvertissementsCalculComponent, ImportHistoriqueComponent, CommonModule, FormsModule, BilanParSecteurComponent]
})
export class DashboardComponent implements OnInit, OnDestroy {
  @ViewChild('consolideCanvas') consolideCanvas?: ElementRef<HTMLCanvasElement>;
  private consolideChart: any = null;
  private ChartCtor: any = null;
  private userService = inject(UserService);

  isAdmin = this.userService.isAdmin;
  isSuperAdmin = this.userService.isSuperAdmin;
  currentYear: number;
  selectedYear: number;
  years: YearRange[] = [];
  sectors: { label: string, value: number }[] = [];
  total = 0;
  avertissementsCalcul: string[] = [];
  sourceBilan?: SyntheseEgesResult['sourceBilan'];
  dateValidation?: string | null;
  limitesBilan: string[] = [];
  sourceConsolidee?: SyntheseEgesResult['sourceBilan'];
  limitesConsolidees: string[] = [];
  libelleTotal=libelleTotalBilan;
  avertissementsConsolides: string[] = [];
  private requeteSynthese = 0;
  private requeteConsolidee = 0;
  establishmentName = '';
  consolideData?: SyntheseConsolidee;
  rawConsolideData?: SyntheseConsolidee;
  selectedConsolideEntiteIds = new Set<number>();
  private consolideSelectionInitialized = false;
  superAdminTab: 'consolide' | 'saisie' = 'consolide';
  superAdminEntites: { id: number; nom: string }[] = [];
  consolideSectors: { label: string, value: number }[] = [];
  selectedYearLabel = '';

  onglets = [
    { label: 'General', statusKey: ONGLET_KEYS.General, route: ONGLET_KEYS.General },
    { label: 'Energie', statusKey: ONGLET_KEYS.Energie, route: ONGLET_KEYS.Energie },
    { label: 'Emissions fugitives', statusKey: ONGLET_KEYS.EmissionsFugitives, route: ONGLET_KEYS.EmissionsFugitives },
    { label: 'Mobilité dom-trav', statusKey: ONGLET_KEYS.MobiliteDomTrav, route: ONGLET_KEYS.MobiliteDomTrav },
    { label: 'Autre mob fr', statusKey: ONGLET_KEYS.AutreMobFr, route: ONGLET_KEYS.AutreMobFr },
    { label: 'Mob internatio', statusKey: ONGLET_KEYS.MobInternationale, route: ONGLET_KEYS.MobInternationale },
    { label: 'Bâtiments', statusKey: ONGLET_KEYS.Batiments, route: ONGLET_KEYS.Batiments },
    { label: 'Parkings', statusKey: ONGLET_KEYS.Parkings, route: ONGLET_KEYS.Parkings },
    { label: 'Auto', statusKey: ONGLET_KEYS.Auto, route: ONGLET_KEYS.Auto },
    { label: 'Numérique', statusKey: ONGLET_KEYS.Numerique, route: ONGLET_KEYS.Numerique },
    { label: 'Autres immob', statusKey: ONGLET_KEYS.AutreImmob, route: ONGLET_KEYS.AutreImmob },
    { label: 'Achats', statusKey: ONGLET_KEYS.Achats, route: ONGLET_KEYS.Achats },
    { label: 'Déchets', statusKey: ONGLET_KEYS.Dechets, route: ONGLET_KEYS.Dechets }
  ];

  constructor(
    private router: Router,
    private statusService: OngletStatusService,
    private ongletService: OngletService,
    private yearService: AnneeService,
    private syntheseService: SyntheseEgesService,
    private auth: AuthService,
    private paramService: ParamService
  ) {
    this.currentYear = this.yearService.getCurrentAcademicYear();
    this.selectedYear = this.currentYear;
    const user = this.auth.getUserInfo()();
    if (user?.entiteId) {
      this.entiteId = user.entiteId;
    } else {
      console.error('Impossible de récupérer l’entiteId de l’utilisateur.');
    }
    this.establishmentName = (user?.entiteNom ?? '').trim();
  }
  @Input() entiteId!: number;
  ongletIdMap: { [key: string]: number } = {};
  statuses: Record<string, boolean> = {};

  ngOnInit(): void {
    this.currentYear = this.yearService.getCurrentAcademicYear();
    this.years = Array.from({ length: this.currentYear - 2018 }, (_, i) => {
      const end = this.currentYear - i;
      const start = end - 1;
      return { label: `${start}-${end}`, value: end };
    });

    this.selectedYear = this.yearService.getSelectedYear();
    this.updateSelectedYearLabel();

    this.statusService.statuses$.subscribe((s: Record<string, boolean>) => {
      this.statuses = s;
    });

    if (this.isSuperAdmin()) {
      this.fetchConsolide();
      this.loadSuperAdminEntites();
      return;
    }

    if (this.entiteId) { this.fetchSectors(); }
    this.ongletService
      .getStatutsParEntiteEtAnnee(this.entiteId, this.currentYear)?.subscribe({
        next: (result) => {
          this.statusService.setStatuses(result);
        },
        error: (err) => {
          console.error('Erreur récupération statuts:', err);
        }
      });
    this.loadOngletIds();
    this.loadOngletStatuses();
  }

  private loadSuperAdminEntites(): void {
    const token = this.auth.getToken();
    if (!token) return;
    const headers = { Authorization: `Bearer ${token}` };
    this.paramService.getAllEntiteNomId(headers).subscribe({
      next: (list) => {
        this.superAdminEntites = (list || []).filter(e => {
          const nom = (e.nom || '').toLowerCase();
          return !nom.includes('superadmin') && nom !== 'global_default';
        });
        const storedId = this.ongletService.getSelectedEntiteId();
        const match = this.superAdminEntites.find(e => e.id === storedId) ?? this.superAdminEntites[0];
        if (match) {
          this.entiteId = match.id;
          this.establishmentName = match.nom;
          this.ongletService.setSelectedEntiteId(match.id);
          this.loadOngletIds();
          this.loadOngletStatuses();
          this.fetchSectors();
        }
      },
      error: (err) => console.error('Erreur chargement entités SuperAdmin:', err)
    });
  }

  onSuperAdminSaisieEntiteChange(entiteId: number | string): void {
    const id = Number(entiteId);
    if (!id) return;
    this.entiteId = id;
    this.establishmentName = this.superAdminEntites.find(e => e.id === id)?.nom ?? '';
    this.ongletService.setSelectedEntiteId(id);
    this.loadOngletIds();
    this.loadOngletStatuses();
    this.fetchSectors();
  }

  getStatus(key: string): boolean {
    return this.statuses[key] ?? false;
  }

  goToSaisie(onglet: { statusKey: string; route: string }): void {
    const id = this.ongletIdMap[onglet.statusKey];
    if (id) {
      this.router.navigate([`/${onglet.route}/${id}`]);
    } else {
      console.error('ID onglet introuvable pour', onglet.statusKey, 'année', this.selectedYear);
    }
  }

  goToGeneralOnglet(): void {
    const ongletId = this.ongletIdMap['generalOnglet'];
    if (ongletId) {
      this.router.navigate([`/generalOnglet/${ongletId}`]);
    } else {
      console.error('ID onglet général introuvable pour l\'année', this.selectedYear);
    }
  }

  onYearChange(newYear: number): void {
    this.selectedYear = newYear;
    this.yearService.setSelectedYear(newYear);
    this.updateSelectedYearLabel();
    this.loadOngletIds();
    this.loadOngletStatuses();
    if (this.isSuperAdmin()) { this.fetchConsolide(); }
    if (this.entiteId) { this.fetchSectors(); }
  }

  rafraichirBilansHistoriques(): void {
    if (this.isSuperAdmin()) this.fetchConsolide();
    if (this.entiteId) this.fetchSectors();
  }

  private updateSelectedYearLabel(): void {
    const match = this.years.find((year) => year.value === this.selectedYear);
    if (match) {
      this.selectedYearLabel = match.label;
      return;
    }
    if (this.selectedYear) {
      this.selectedYearLabel = `${this.selectedYear - 1}-${this.selectedYear}`;
    } else {
      this.selectedYearLabel = '';
    }
  }

  get dashboardSubtitle(): string {
    const establishment = this.establishmentName.trim() || 'votre établissement';
    return `État d’avancement de la saisie des données de l'établissement ${establishment} sur l'année ${this.displayYearRange}`;
  }

  private get displayYearRange(): string {
    if (this.selectedYearLabel) {
      return this.selectedYearLabel;
    }
    if (this.selectedYear) {
      return `${this.selectedYear - 1}-${this.selectedYear}`;
    }
    const fallback = this.currentYear || new Date().getFullYear();
    return `${fallback - 1}-${fallback}`;
  }

  loadOngletIds(): void {
    this.ongletService.getOngletIds(this.entiteId, this.selectedYear)?.subscribe({
      next: (result) => {
        if (!result[ONGLET_KEYS.MobInternationale] && result['mobInternationalOnglet']) {
          result[ONGLET_KEYS.MobInternationale] = result['mobInternationalOnglet'];
          delete result['mobInternationalOnglet'];
        }
        this.ongletIdMap = result;
      },
      error: (err) => {
        console.error('Erreur récupération onglet IDs:', err);
      }
    });
  }

  fetchSectors(): void {
    const user = this.auth.getUserInfo()();
    const entiteId = this.entiteId || user?.entiteId || user?.entiteID;
    const currentYear = this.selectedYear;

    if (!entiteId) return;
    const requete = ++this.requeteSynthese;
    this.sectors = [];
    this.total = 0;
    this.sourceBilan=undefined;this.dateValidation=null;this.limitesBilan=[];
    this.avertissementsCalcul = ['Chargement de la synthèse.'];

    this.syntheseService.getSynthese(entiteId, currentYear)?.subscribe({
      next: (res) => {
        if (requete !== this.requeteSynthese) return;
        this.avertissementsCalcul = avertissementsSynthese(res);
        this.sourceBilan=res.sourceBilan;this.dateValidation=res.dateValidationReconciliation;this.limitesBilan=res.limitesBilan??[];
        const mapping: Record<string, number | null | undefined> = {
          'Emissions fugitives': res.emissionFugitivesGlobal,
          'Energie': res.energieGlobal,
          'Déplacements domicile - travail': res.mobiliteDomicileTravailGlobal,
          'Autres déplacements France': res.autreMobiliteFrGlobal,
          'Déplacements internationaux': res.mobiliteInternationalGlobal,
          'Bâtiments, mobilier et parkings': res.batimentParkingGlobal,
          'Numérique': res.numeriqueGlobal,
          'Autres immobilisations': res.autreImmobilisationGlobal,
          'Achats': res.achatGlobal,
          'Déchets': res.dechetGlobal
        };

        this.sectors = Object.entries(mapping).map(([label, value]) => {
          const num = valeurCalculable(value);
          return {
            label,
            value: num
            };
        });
        this.total = valeurCalculable(res.bilanCarboneTotalGlobal);
      },
      error: err => {
        if (requete !== this.requeteSynthese) return;
        this.avertissementsCalcul = ['Synthèse indisponible.'];
        console.error('Erreur fetchSectors:', err);
      }
    });
  }


  loadOngletStatuses(): void {
    this.ongletService.getOngletStatuses(this.entiteId, this.selectedYear)?.subscribe({
      next: (result) => {
        if (!result[ONGLET_KEYS.MobInternationale] && result['mobInternationalOnglet']) {
          result[ONGLET_KEYS.MobInternationale] = result['mobInternationalOnglet'];
          delete result['mobInternationalOnglet'];
        }
        this.statuses = result;
        this.statusService.setStatuses(result);
      },
      error: (err) => {
        console.error('Erreur récupération statut onglets:', err);
      }
    });
  }

  fetchConsolide(): void {
    const requete = ++this.requeteConsolidee;
    this.consolideData = undefined;
    this.rawConsolideData = undefined;
    this.avertissementsConsolides = ['Chargement de la synthèse consolidée.'];
    this.syntheseService.getSyntheseConsolidee(this.selectedYear)?.subscribe({
      next: data => {
        if (requete !== this.requeteConsolidee) return;
        this.rawConsolideData = data;
        if (!this.consolideSelectionInitialized) {
          this.selectedConsolideEntiteIds = new Set((data.entites || []).map(e => e.entiteId));
          this.consolideSelectionInitialized = true;
        }
        this.recomputeConsolideView();
      },
      error: err => {
        if (requete !== this.requeteConsolidee) return;
        this.avertissementsConsolides = ['Synthèse consolidée indisponible.'];
        console.error('Erreur synthèse consolidée Super Admin', err);
      }
    });
  }

  get availableConsolideEntites(): EntiteSyntheseItem[] {
    return this.rawConsolideData?.entites ?? [];
  }

  isConsolideEntiteSelected(entiteId: number): boolean {
    return this.selectedConsolideEntiteIds.has(entiteId);
  }

  toggleConsolideEntite(entiteId: number): void {
    if (this.selectedConsolideEntiteIds.has(entiteId)) {
      this.selectedConsolideEntiteIds.delete(entiteId);
    } else {
      this.selectedConsolideEntiteIds.add(entiteId);
    }
    this.recomputeConsolideView();
  }

  selectAllConsolideEntites(): void {
    this.selectedConsolideEntiteIds = new Set(this.availableConsolideEntites.map(e => e.entiteId));
    this.recomputeConsolideView();
  }

  deselectAllConsolideEntites(): void {
    this.selectedConsolideEntiteIds.clear();
    this.recomputeConsolideView();
  }

  private recomputeConsolideView(): void {
    if (!this.rawConsolideData) return;

    const filteredEntites = (this.rawConsolideData.entites || []).filter(e =>
      this.selectedConsolideEntiteIds.has(e.entiteId)
    );

    const sumField = (key: keyof SyntheseEgesResult): number =>
      filteredEntites.reduce((acc, item) => {
        const valeur = item.synthese?.[key];
        return acc + (typeof valeur === 'number' && Number.isFinite(valeur) ? valeur : 0);
      }, 0);

    this.sourceConsolidee=filteredEntites.some(e=>e.synthese.sourceBilan==='RECONCILIE')?'CONSOLIDE_MIXTE':undefined;
    this.limitesConsolidees=filteredEntites.flatMap(e=>(e.synthese.limitesBilan??[]).map(l=>e.entiteNom+' : '+l));
    this.avertissementsConsolides = filteredEntites.flatMap(item =>
      avertissementsSynthese(item.synthese).map(message => item.entiteNom + ' : ' + message));
    // Les avertissements propres à la consolidation (ex. débordement) restent visibles.
    this.avertissementsConsolides.push(...avertissementsSynthese(this.rawConsolideData.totalParPoste)
      .filter(message => message.startsWith('Consolidation :') || message.startsWith('Consolidation —')));

    const totalParPoste: SyntheseEgesResult = {
      emissionFugitivesGlobal: sumField('emissionFugitivesGlobal'),
      energieGlobal: sumField('energieGlobal'),
      mobiliteDomicileTravailGlobal: sumField('mobiliteDomicileTravailGlobal'),
      autreMobiliteFrGlobal: sumField('autreMobiliteFrGlobal'),
      mobiliteInternationalGlobal: sumField('mobiliteInternationalGlobal'),
      batimentParkingGlobal: sumField('batimentParkingGlobal'),
      numeriqueGlobal: sumField('numeriqueGlobal'),
      autreImmobilisationGlobal: sumField('autreImmobilisationGlobal'),
      achatGlobal: sumField('achatGlobal'),
      dechetGlobal: sumField('dechetGlobal'),
      bilanCarboneTotalGlobal: sumField('bilanCarboneTotalGlobal'),
      effectifTotal: sumField('effectifTotal')
    };

    const effectifTotalConsolide = Number(totalParPoste.effectifTotal ?? 0);
    const bilanCarboneTotalConsolide = Number(totalParPoste.bilanCarboneTotalGlobal ?? 0);

    this.consolideData = {
      ...this.rawConsolideData,
      nombreEntites: filteredEntites.length,
      effectifTotalConsolide,
      bilanCarboneTotalConsolide,
      totalParPoste,
      entites: filteredEntites
    };

    this.consolideSectors = [
      { label: 'Emissions fugitives', value: Number(totalParPoste.emissionFugitivesGlobal ?? 0) },
      { label: 'Energie', value: Number(totalParPoste.energieGlobal ?? 0) },
      { label: 'Déplacements domicile - travail', value: Number(totalParPoste.mobiliteDomicileTravailGlobal ?? 0) },
      { label: 'Autres déplacements France', value: Number(totalParPoste.autreMobiliteFrGlobal ?? 0) },
      { label: 'Déplacements internationaux', value: Number(totalParPoste.mobiliteInternationalGlobal ?? 0) },
      { label: 'Bâtiments, mobilier et parkings', value: Number(totalParPoste.batimentParkingGlobal ?? 0) },
      { label: 'Numérique', value: Number(totalParPoste.numeriqueGlobal ?? 0) },
      { label: 'Autres immobilisations', value: Number(totalParPoste.autreImmobilisationGlobal ?? 0) },
      { label: 'Achats', value: Number(totalParPoste.achatGlobal ?? 0) },
      { label: 'Déchets', value: Number(totalParPoste.dechetGlobal ?? 0) }
    ];

    if (filteredEntites.length === 0) {
      if (this.consolideChart?.destroy) {
        this.consolideChart.destroy();
        this.consolideChart = null;
      }
      return;
    }

    this.renderConsolideChart();
  }

  consolideChartMode: 'absolu' | 'relatif' = 'absolu';

  ngOnDestroy(): void {
    if (this.consolideChart?.destroy) {
      this.consolideChart.destroy();
    }
  }

  setConsolideChartMode(mode: 'absolu' | 'relatif'): void {
    this.consolideChartMode = mode;
    this.renderConsolideChart();
  }

  getEntityRelatif(item: any): number {
    const total = Number(item?.synthese?.bilanCarboneTotalGlobal || 0);
    const usagers = Number(item?.synthese?.effectifTotal || 0);
    return usagers > 0 ? total / usagers : 0;
  }

  getGlobalRelatif(): number {
    if (!this.consolideData) return 0;
    const total = Number(this.consolideData.bilanCarboneTotalConsolide || 0);
    const usagers = Number(this.consolideData.effectifTotalConsolide || 0);
    return usagers > 0 ? total / usagers : 0;
  }

  async renderConsolideChart(): Promise<void> {
    if (!this.consolideData?.entites?.length) return;
    if (!this.ChartCtor) {
      const mod = await import('chart.js/auto');
      this.ChartCtor = mod.default || (mod as any);
    }
    setTimeout(() => {
      const canvas = this.consolideCanvas?.nativeElement || (document.getElementById('consolide-entities-chart') as HTMLCanvasElement | null);
      if (!canvas || !this.ChartCtor || !this.consolideData) return;
      const ctx = canvas.getContext('2d');
      if (!ctx) return;

      if (this.consolideChart?.destroy) {
        this.consolideChart.destroy();
      }

      const entites = this.consolideData.entites;
      const labels = entites.map((e: any) => e.entiteNom);
      const isRelatif = this.consolideChartMode === 'relatif';
      const div = (item: any, val: number) => {
        if (!isRelatif) return Number(val.toFixed(2));
        const u = Number(item?.synthese?.effectifTotal || 0);
        return u > 0 ? Number((val / u).toFixed(3)) : 0;
      };

      const categories = [
        {
          label: 'Énergie & Fugitives',
          color: '#E69F00',
          getValue: (s: any) => Number(s.energieGlobal || 0) + Number(s.emissionFugitivesGlobal || 0)
        },
        {
          label: 'Mobilités',
          color: '#0072B2',
          getValue: (s: any) => Number(s.mobiliteDomicileTravailGlobal || 0) + Number(s.autreMobiliteFrGlobal || 0) + Number(s.mobiliteInternationalGlobal || 0)
        },
        {
          label: 'Bâtiments & Parkings',
          color: '#F0E442',
          getValue: (s: any) => Number(s.batimentParkingGlobal || 0)
        },
        {
          label: 'Numérique & Immobilisations',
          color: '#009E73',
          getValue: (s: any) => Number(s.numeriqueGlobal || 0) + Number(s.autreImmobilisationGlobal || 0)
        },
        {
          label: 'Achats & Déchets',
          color: '#CC79A7',
          getValue: (s: any) => Number(s.achatGlobal || 0) + Number(s.dechetGlobal || 0)
        }
      ];

      const datasets = categories.map(cat => ({
        label: cat.label,
        data: entites.map((item: any) => div(item, cat.getValue(item.synthese || {}))),
        backgroundColor: cat.color,
        borderRadius: 4,
        maxBarThickness: 64
      }));

      const unit = isRelatif ? 'tCO₂e / usager' : 'tCO₂e';

      this.consolideChart = new this.ChartCtor(ctx, {
        type: 'bar',
        data: { labels, datasets },
        options: {
          responsive: true,
          maintainAspectRatio: false,
          scales: {
            x: { stacked: true, grid: { display: false } },
            y: {
              stacked: true,
              beginAtZero: true,
              title: { display: true, text: isRelatif ? 'Émissions par usager (tCO₂e/usager)' : 'Émissions totales (tCO₂e)' }
            }
          },
          plugins: {
            legend: { position: 'top' },
            tooltip: {
              callbacks: {
                label: (context: any) => `${context.dataset.label} : ${context.parsed.y} ${unit}`
              }
            }
          }
        }
      });
    }, 0);
  }

  onSuperAdminYearChange(year: number): void {
    this.selectedYear = Number(year);
    this.selectedYearLabel = `${this.selectedYear - 1}-${this.selectedYear}`;
    this.fetchConsolide();
  }

}
