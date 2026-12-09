import { Component, OnInit, AfterViewInit, OnDestroy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import jsPDF from 'jspdf';
import autoTable from 'jspdf-autotable';

import { TrajectoireService, TrajectoireResponse } from '../../../services/trajectoire.service';
import { UserService } from '../../../services/user.service';
import { AuthService } from '../../../services/auth.service';
import { ParamService } from '../../params/params.service';
import { Trajectoire, TrajectoirePosteReglage } from '../../../models/trajectoire.model';

interface PosteEmission {
  id: string;
  nom: string;
  emissionsReference: number;
  emissionsReferenceParUsager?: number | null;
  effectifTotal?: number | null;
  reductionBasePct: number; // réglage poste par poste (modifiable en mode avancé)
  locked?: boolean;
}
interface TableRow {
  label: string;
  values: number[];
  dropBetweenPct: number;
  annualRequiredPct: number;
}

interface StoredSettings {
  reduction: number;
  lockGlobal: boolean;
  startYear: number;
  endYear: number;
  postes: Record<string, number>; // id -> reductionBasePct
}

// 🎨 Palette Okabe–Ito (daltonien-friendly)
const POSTES_COLORS: Record<string, string> = {
  'energie': '#E69F00',
  'autres-deplacements': '#56B4E9',
  'numerique': '#009E73',
  'batiments': '#F0E442',
  'mobilite-dom-tram': '#0072B2',
  'dechets': '#D55E00',
  'achats': '#CC79A7',
  'autres-immobilisations': '#000000',
  'emissions-fugitives': '#999999'
};

// Les valeurs par défaut des postes sont désormais fournies par le backend

const STORAGE_KEY = 'trajectoire_carbone_settings_v1';

@Component({
  selector: 'app-trajectoire-carbone',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './trajectoire-carbone-page.component.html',
  styleUrls: ['./trajectoire-carbone-page.component.scss']
})
export class TrajectoireCarbonePageComponent implements OnInit, AfterViewInit, OnDestroy {

  // Bornes
  readonly REF_YEAR = 2019;
  readonly MAX_YEAR = 2050;

  // Contrôles principaux
  allowedYears: number[] = [];
  startYear = 2019;
  endYear   = 2030;
  reduction = 32;             // objectif global %
  showAdvanced = false;       // affichage panneau avancé
  lockGlobal = false;         // 🔒 verrouiller la cible globale ?

  // Données
  postes: PosteEmission[] = [];
  private defaultPostes: PosteEmission[] = []; // pour réinitialiser
  private persistedPosteReglages: TrajectoirePosteReglage[] | null = null;
  years: number[] = [];
  tableRows: TableRow[] = [];
  totalRow: TableRow = { label: 'Total', values: [], dropBetweenPct: 0, annualRequiredPct: 0 };

  // Mode d'affichage : absolue (tCO2e) ou relative (kgCO2e/usager)
  displayMode: 'absolue' | 'relative' = 'absolue';
  effectifTotal: number | null = null;
  private realEffectifTotal: number | null = null;
  private realPostesParUsager = new Map<string, number | null>();
  private readonly MOCK_EFFECTIF_TOTAL = 5000;

  // Chart.js
  private chart: any = null;
  private ChartCtor: any = null;

  constructor(
    private router: Router,
    private trajectoireSrv: TrajectoireService,
    private userService: UserService,
    private authService: AuthService,
    private paramService: ParamService
  ) {}

  useMockData = false;
  warnings: string[] = [];
  private lastPayload: TrajectoireResponse | null = null;
  isSuperAdmin = false;
  isAdmin = false;
  entiteName = '';
  selectedEntiteId = 0;
  entites: { id: number; nom: string }[] = [];
  private readonly defaultEntiteLabel = 'Toutes les entités (global)';

  get canEdit(): boolean {
    return this.isSuperAdmin || (this.isAdmin && this.selectedEntiteId > 0 && this.selectedEntiteId === Number(this.userService.entiteId()));
  }

  get hasRelativeData(): boolean {
    return this.effectifTotal !== null && this.effectifTotal > 0 &&
      this.postes.some(p => typeof p.emissionsReferenceParUsager === 'number');
  }

  get isRelativeMode(): boolean {
    return this.displayMode === 'relative' && this.hasRelativeData;
  }

  get unitLabel(): string {
    return this.isRelativeMode ? 'kgCO₂e/usager' : 'tCO₂e';
  }

  setDisplayMode(mode: 'absolue' | 'relative'): void {
    if (this.displayMode === mode) return;
    this.displayMode = mode;
    this.generateTableRows();
    this.ensureChart();
    this.updateChartData(true);
  }

  private getReferenceValue(p: PosteEmission): number {
    return this.isRelativeMode ? (p.emissionsReferenceParUsager ?? 0) : p.emissionsReference;
  }

  private authHeaders(token: string) {
    return token ? { Authorization: `Bearer ${token}` } : {};
  }

  // ===== Lifecycle =====
  ngOnInit(): void {
    this.allowedYears = Array.from({ length: this.MAX_YEAR - this.REF_YEAR + 1 }, (_, i) => this.REF_YEAR + i);
  // Les données initiales proviennent du backend

    const token = this.authService.getToken();
    this.isSuperAdmin = this.userService.isSuperAdmin();
    this.isAdmin = !!this.userService.isAdmin?.();
    this.entiteName = this.userService.entite();
    const entiteIdFromUser = Number(this.userService.entiteId());
    if (!token) {
      this.router.navigate(['/login']);
      return;
    }

    const entiteId = this.isSuperAdmin ? 0 : entiteIdFromUser;
    this.selectedEntiteId = entiteId;

    if (!this.isSuperAdmin && !entiteId) {
      this.router.navigate(['/login']);
      return;
    }

    if (this.isSuperAdmin) {
      this.entiteName = this.defaultEntiteLabel;
      this.loadEntites(token);
    }

    this.loadData(entiteId);

  }

  async ngAfterViewInit(): Promise<void> {
    await this.initChartIfPossible();
    this.ensureChart();
    this.updateChartData(true);
    this.chart?.update(); // affichage initial garanti
  }

  ngOnDestroy(): void { if (this.chart?.destroy) this.chart.destroy(); }

  onToggleMock(useMock: boolean): void {
    this.useMockData = useMock;
    this.syncMockRelativeData();
    const dto = this.useMockData
      ? (this.lastPayload?.mock ?? this.lastPayload?.real ?? null)
      : (this.lastPayload?.real ?? null);
    this.applyTrajectory(dto);
  }

  private syncMockRelativeData(): void {
    if (this.useMockData && (this.realEffectifTotal === null || this.realEffectifTotal <= 0)) {
      this.effectifTotal = this.MOCK_EFFECTIF_TOTAL;
      this.postes.forEach(p => {
        p.emissionsReferenceParUsager = (p.emissionsReference * 1000) / this.MOCK_EFFECTIF_TOTAL;
      });
    } else {
      this.effectifTotal = this.realEffectifTotal;
      this.postes.forEach(p => {
        p.emissionsReferenceParUsager = this.realPostesParUsager.get(p.id) ?? null;
      });
    }
  }

  propagateGlobal(): void {
    if (!this.isSuperAdmin) return;
    this.trajectoireSrv.propagateGlobal().subscribe({
      next: () => {
        alert('Trajectoire globale appliquée à toutes les entités');
      },
      error: () => {
        alert('Erreur lors de l\'application globale');
      }
    });
  }

  onEntiteChange(entiteId: number | string): void {
    if (!this.isSuperAdmin) return;
    this.selectedEntiteId = Number(entiteId);
    const found = this.entites.find(e => e.id === this.selectedEntiteId);
    this.entiteName = found?.nom ?? (this.selectedEntiteId === 0 ? this.defaultEntiteLabel : this.entiteName);
    this.loadData(this.selectedEntiteId);
  }

  private loadEntites(token: string): void {
    const headers = this.authHeaders(token);
    this.paramService.getAllEntiteNomId(headers).subscribe({
      next: (list) => {
        const filtered = (list || []).filter(e => {
          const nom = (e.nom || '').toLowerCase();
          return nom !== 'global_default' && !nom.includes('superadmin');
        });
        const base = [{ id: 0, nom: this.defaultEntiteLabel }];
        this.entites = base.concat(filtered);

        // Si sélection courante absente de la liste, revenir sur le global
        const found = this.entites.find(e => e.id === this.selectedEntiteId);
        if (!found) {
          this.selectedEntiteId = 0;
          this.entiteName = this.defaultEntiteLabel;
        } else {
          this.entiteName = found.nom;
        }
      },
      error: _ => {
        this.warnings = ['Impossible de charger la liste des entités'];
      }
    });
  }

  private loadData(entiteId: number): void {
    if (entiteId === null || entiteId === undefined) return;

    this.trajectoireSrv.get(entiteId).subscribe({
      next: (resp: TrajectoireResponse) => {
        this.lastPayload = resp;
        this.warnings = resp.warnings ?? [];
        const dto = this.useMockData ? (resp.mock ?? resp.real ?? null) : (resp.real ?? null);
        this.selectedEntiteId = entiteId;
        this.applyTrajectory(dto);
      },
      error: _ => {
        this.lastPayload = null;
        this.warnings = ['Erreur lors du chargement de la trajectoire'];
        this.applyTrajectory(null);
      }
    });

    this.loadPostesDefaults(entiteId);
  }

  private loadPostesDefaults(entiteId: number, referenceYear?: number): void {
    this.trajectoireSrv.getPostesDefaults(entiteId, referenceYear).subscribe({
      next: (postes) => {
        this.postes = postes.map(p => ({ ...p }));
        this.defaultPostes = postes.map(p => ({ ...p }));
        const withEffectif = postes.find(p => typeof p.effectifTotal === 'number');
        this.realEffectifTotal = withEffectif?.effectifTotal ?? null;
        this.realPostesParUsager.clear();
        postes.forEach(p => {
          this.realPostesParUsager.set(p.id, p.emissionsReferenceParUsager ?? null);
        });
        this.syncMockRelativeData();
        this.applyPersistedPosteReglages();
        this.generateTableRows();
        this.ensureChart();
        this.updateChartData(true);
        this.chart?.update();
      },
      error: _ => {
        this.effectifTotal = null;
        // Pas de postes: rester sur vide, l'UI s'adapte
      }
    });
  }

  // ===== Navigation =====
  goHome(): void { this.router.navigate(['/dashboard']); }

  // ===== Cadran global =====
  get totalFirstYear(): number {
    return this.tableRows.reduce((s, r) => s + (r.values[0] ?? 0), 0);
  }
  get totalLastYear(): number {
    const lastIdx = Math.max(0, this.years.length - 1);
    return this.tableRows.reduce((s, r) => s + (r.values[lastIdx] ?? 0), 0);
  }
  get overallDropBetweenPct(): number {
    const first = this.totalFirstYear;
    const last  = this.totalLastYear;
    if (first <= 0) return 0;
    return Math.round(((last - first) / first) * 100);
  }

  // ===== Utilitaires =====
  private clampPct(x: number): number { return Math.max(0, Math.min(100, x)); }

  private applyTrajectory(dto: Trajectoire | null): void {
    if (dto) {
      this.startYear = dto.referenceYear ?? this.startYear;
      this.endYear = dto.targetYear ?? this.endYear;
      this.reduction = Math.round((dto.targetPercentage ?? this.reduction));
      this.lockGlobal = dto.lockGlobal ?? this.lockGlobal;
      this.persistedPosteReglages = dto.postesReglages ?? [];
    } else {
      this.startYear = this.REF_YEAR;
      this.endYear = 2030;
      this.reduction = 0;
      this.lockGlobal = false;
      this.persistedPosteReglages = [];
    }
    this.rebuildYears();
    this.applyPersistedPosteReglages();
    this.generateTableRows();
    this.ensureChart();
    this.updateChartData(true);
    this.chart?.update();
  }

  private applyPersistedPosteReglages(): void {
    if (!this.persistedPosteReglages || this.persistedPosteReglages.length === 0) return;
    if (!this.postes.length) return;
    const map = new Map<string, number>();
    this.persistedPosteReglages.forEach(r => {
      if (r && typeof r.id === 'string' && r.id.length > 0 && typeof r.reductionBasePct === 'number') {
        map.set(r.id, this.clampPct(r.reductionBasePct));
      }
    });
    if (!map.size) return;
    this.postes.forEach(p => {
      const saved = map.get(p.id);
      if (typeof saved === 'number') {
        p.reductionBasePct = this.clampPct(saved);
      }
    });
  }

  /** Moyenne pondérée ACTUELLE des réglages poste par poste (sans rescaling) en % */
  get weightedCurrentPct(): number {
    const totalRef = this.postes.reduce((s, p) => s + p.emissionsReference, 0);
    if (totalRef <= 0) return 0;
    const frac = this.postes.reduce((s, p) => s + (p.emissionsReference * (this.clampPct(p.reductionBasePct) / 100)), 0) / totalRef;
    return Math.round(frac * 10000) / 100; // 2 décimales
  }
  /** Écart vs. l’objectif global (en points de %) */
  get weightedGapPct(): number {
    return Math.round((this.weightedCurrentPct - this.reduction) * 100) / 100;
  }

  // ===== Persistance =====
  saveSettings(afterSave?: () => void): void {
    if (!this.canEdit) return;

    const payload: StoredSettings = {
      reduction: this.reduction,
      lockGlobal: this.lockGlobal,
      startYear: this.startYear,
      endYear: this.endYear,
      postes: this.postes.reduce<Record<string, number>>((acc, p) => {
        acc[p.id] = this.clampPct(p.reductionBasePct);
        return acc;
      }, {})
    };
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(payload)); } catch {}

    // Sauvegarde back pour l'entité sélectionnée (0 = global par défaut)
    const entiteId = this.selectedEntiteId;
    if (entiteId === null || entiteId === undefined) return;

    const effective = this.getEffectiveReductionsByPoste();
    const dto: Trajectoire = {
      entiteId,
      referenceYear: this.startYear,
      targetYear: this.endYear,
      targetPercentage: this.reduction,
      lockGlobal: this.lockGlobal,
      postesReglages: this.postes.map(p => ({
        id: p.id,
        reductionBasePct: Math.round(effective.get(p.id) ?? p.reductionBasePct)
      }))
    };

    this.trajectoireSrv.upsert(entiteId, dto).subscribe({
      next: (saved) => {
        this.lockGlobal = saved.lockGlobal ?? this.lockGlobal;
        this.persistedPosteReglages = saved.postesReglages ?? dto.postesReglages ?? [];
        if (afterSave) afterSave();
      },
      error: () => {}
    });
  }

  // Public wrapper to ensure template can call a clearly public method in all build modes
  saveSettingsPublic(): void {
    this.saveSettings();
  }

  private loadSettings(): void {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) return;
      const s = JSON.parse(raw) as Partial<StoredSettings>;
      if (typeof s.reduction === 'number') this.reduction = this.clampPct(s.reduction);
      if (typeof s.lockGlobal === 'boolean') this.lockGlobal = s.lockGlobal;
      if (typeof s.startYear === 'number') this.startYear = Math.max(this.REF_YEAR, Math.min(this.MAX_YEAR, s.startYear));
      if (typeof s.endYear === 'number')   this.endYear   = Math.max(this.REF_YEAR, Math.min(this.MAX_YEAR, s.endYear));
      if (s.postes && typeof s.postes === 'object') {
        this.postes.forEach(p => {
          const saved = s.postes![p.id];
          if (typeof saved === 'number') p.reductionBasePct = this.clampPct(saved);
        });
      }
    } catch { /* ignore */ }
  }

  // ===== Réductions effectives par poste =====
  private computeGlobalAdjustedReductions(): Map<string, number> {
    const map = new Map<string, number>();
    const total = this.postes.reduce((sum, p) => sum + p.emissionsReference, 0);
    const unlocked = this.postes.filter(p => !p.locked);
    this.postes.filter(p => p.locked).forEach(p => map.set(p.id, this.clampPct(p.reductionBasePct)));

    if (unlocked.length === 0) {
      return map;
    }
    if (total <= 0) {
      unlocked.forEach(p => map.set(p.id, this.clampPct(this.reduction)));
      return map;
    }

    const lockedWeighted = this.postes
      .filter(p => p.locked)
      .reduce((sum, p) => sum + p.emissionsReference * this.clampPct(p.reductionBasePct), 0);
    const targetUnlocked = this.reduction * total - lockedWeighted;

    // Ajustement commun sur les postes non verrouillés, borné à [0, 100].
    let low = -100, high = 100;
    for (let i = 0; i < 40; i++) {
      const delta = (low + high) / 2;
      const weighted = unlocked.reduce((sum, p) =>
        sum + p.emissionsReference * this.clampPct(p.reductionBasePct + delta), 0);
      if (weighted < targetUnlocked) low = delta;
      else high = delta;
    }
    const delta = (low + high) / 2;
    unlocked.forEach(p => map.set(p.id, this.clampPct(p.reductionBasePct + delta)));
    return map;
  }

  private getEffectiveReductionsByPoste(): Map<string, number> {
    if (!this.lockGlobal) {
      const map = new Map<string, number>();
      this.postes.forEach(p => map.set(p.id, this.clampPct(p.reductionBasePct)));
      return map;
    }
    return this.computeGlobalAdjustedReductions();
  }

  /** Rééquilibre les autres postes non verrouillés pour conserver l’objectif global (lockGlobal = true) */
  private rebalanceOthersToKeepGlobal(changedId: string): void {
    const totalRef = this.postes.reduce((s, p) => s + p.emissionsReference, 0);
    if (totalRef <= 0) return;

    const changed = this.postes.find(p => p.id === changedId);
    if (!changed || changed.locked) return;

    const targetTotal = this.reduction * totalRef;
    const lockedContribution = this.postes
      .filter(p => p.id !== changedId && p.locked)
      .reduce((s, p) => s + p.emissionsReference * this.clampPct(p.reductionBasePct), 0);
    const adjustableOthers = this.postes.filter(p => p.id !== changedId && !p.locked);
    const adjustableWeight = adjustableOthers.reduce((s, p) => s + p.emissionsReference, 0);

    let pct = this.clampPct(changed.reductionBasePct);
    if (changed.emissionsReference > 0) {
      const rawMin = (targetTotal - lockedContribution - 100 * adjustableWeight) / changed.emissionsReference;
      const rawMax = (targetTotal - lockedContribution) / changed.emissionsReference;
      const minPct = this.clampPct(Math.min(rawMin, rawMax));
      const maxPct = this.clampPct(Math.max(rawMin, rawMax));
      pct = Math.max(minPct, Math.min(maxPct, pct));
    }
    changed.reductionBasePct = pct;

    if (adjustableOthers.length === 0 || adjustableWeight <= 0) return;

    const targetOthers = targetTotal - lockedContribution - changed.emissionsReference * pct;
    let low = -100, high = 100;
    for (let i = 0; i < 40; i++) {
      const delta = (low + high) / 2;
      const weighted = adjustableOthers.reduce((s, p) =>
        s + p.emissionsReference * this.clampPct(p.reductionBasePct + delta), 0);
      if (weighted < targetOthers) low = delta;
      else high = delta;
    }
    const delta = (low + high) / 2;
    adjustableOthers.forEach(p => {
      p.reductionBasePct = this.clampPct(p.reductionBasePct + delta);
    });
  }

  // ===== Génération séries & tableau =====
  private rebuildYears(): void {
    if (this.endYear < this.startYear) [this.startYear, this.endYear] = [this.endYear, this.startYear];
    this.startYear = Math.max(this.REF_YEAR, Math.min(this.MAX_YEAR, this.startYear));
    this.endYear   = Math.max(this.REF_YEAR, Math.min(this.MAX_YEAR, this.endYear));
    this.years = Array.from({ length: this.endYear - this.startYear + 1 }, (_, i) => this.startYear + i);
  }

  private computeDrops(values: number[]): { dropBetweenPct: number; annualRequiredPct: number } {
    const first = values[0] ?? 0;
    const last  = values[values.length - 1] ?? 0;
    const span  = Math.max(1, this.years.length - 1);
    const dropBetweenPct = first > 0 ? Math.round(((last - first) / first) * 100) : 0;
    const annualRequiredPct =
      (first > 0 && last >= 0)
        ? Math.round(((Math.pow((last || 0.000001) / first, 1 / span) - 1) * 100) * 100) / 100
        : 0;
    return { dropBetweenPct, annualRequiredPct };
  }

  private generateTableRows(): void {
    const effReductions = this.getEffectiveReductionsByPoste(); // % par poste

    this.tableRows = this.postes.map(p => {
      const targetPct = effReductions.get(p.id) ?? 0;
      const startVal  = this.getReferenceValue(p);
      const endVal    = startVal * (1 - targetPct / 100);

      // Trajectoire linéaire start -> end sur la période visible
      const n = Math.max(1, this.years.length - 1);
      const values = this.years.map((_, idx) => {
        const t = n > 0 ? idx / n : 0;
        return startVal + (endVal - startVal) * t;
      });

      const { dropBetweenPct, annualRequiredPct } = this.computeDrops(values);
      return { label: p.nom, values, dropBetweenPct, annualRequiredPct };
    });

    const totalValues = this.years.map((_, idx) =>
      this.tableRows.reduce((sum, r) => sum + (r.values[idx] ?? 0), 0)
    );
    const totalDrops = this.computeDrops(totalValues);
    this.totalRow = {
      label: 'Total',
      values: totalValues,
      dropBetweenPct: totalDrops.dropBetweenPct,
      annualRequiredPct: totalDrops.annualRequiredPct
    };
  }

  // ===== Interactions =====
  onReductionInput(evt: Event): void {
    if (!this.canEdit) return;

    const t = evt.target as HTMLInputElement | null;
    if (t) this.reduction = this.clampPct(Number(t.value));
    const adjusted = this.computeGlobalAdjustedReductions();
    this.postes.forEach(p => {
      p.reductionBasePct = adjusted.get(p.id) ?? this.reduction;
    });
    this.generateTableRows();
    this.updateChartData(true);
    this.saveSettings();
  }

  onStartYearSelect(val: number | string): void {
    if (!this.canEdit) return;

    this.startYear = Number(val);
    this.rebuildYears();
    this.generateTableRows();
    this.updateChartData(true);
    this.loadPostesDefaults(this.selectedEntiteId, this.startYear);
    this.saveSettings();
  }

  onEndYearSelect(val: number | string): void {
    if (!this.canEdit) return;

    this.endYear = Number(val);
    this.rebuildYears();
    this.generateTableRows();
    this.updateChartData(true);
    this.saveSettings(() => this.loadData(this.selectedEntiteId));
  }

  toggleAdvancedMode(): void {
    this.showAdvanced = !this.showAdvanced;
  }

  get unlockedPostesCount(): number {
    return this.postes.filter(p => !p.locked).length;
  }

  togglePosteLock(id: string): void {
    if (!this.canEdit) return;
    const p = this.postes.find(x => x.id === id);
    if (!p) return;
    p.locked = !p.locked;
  }

  /** Quand un slider de poste bouge. Si lockGlobal, on rééquilibre les autres postes. */
  onPosteReductionChange(changedId?: string): void {
    if (!this.canEdit) return;

    if (this.lockGlobal && changedId) {
      this.rebalanceOthersToKeepGlobal(changedId);
    } else if (changedId) {
      const p = this.postes.find(x => x.id === changedId);
      if (p && !p.locked) p.reductionBasePct = this.clampPct(p.reductionBasePct);
    }
    this.generateTableRows();
    this.updateChartData(true);
    this.saveSettings();
  }

  /** 🔄 Réinitialise tous les postes à leurs valeurs par défaut */
  resetPostes(): void {
    if (!this.canEdit) return;

    this.postes = this.defaultPostes.map(p => ({ ...p, locked: false }));
    this.generateTableRows();
    this.updateChartData(true);
    this.saveSettings();
  }

  // ===== Chart.js (robuste) =====
  private async initChartIfPossible() {
    const ChartModule = await import('chart.js/auto');
    this.ChartCtor = ChartModule.default || (ChartModule as any);
    console.log('[Trajectoire] Chart.js module chargé:', !!this.ChartCtor);
  }

  private ensureChart(): void {
    if (!this.ChartCtor || this.chart) return;

    const canvas = document.getElementById('trajectory-chart') as HTMLCanvasElement | null;
    if (!canvas) {
      console.warn('[Trajectoire] Canvas trajectory-chart introuvable');
      return;
    }
    const ctx = canvas.getContext('2d');
    if (!ctx) {
      console.warn('[Trajectoire] Contexte 2D non disponible pour le canvas');
      return;
    }

    const datasets = this.postes.map(p => ({
      label: p.nom,
      data: [],
      backgroundColor: this.hexToRgba(POSTES_COLORS[p.id] || '#777', 0.85),
      borderColor: POSTES_COLORS[p.id] || '#777',
      borderWidth: 1.5,
      stack: 'emissions'
    }));
    console.log('[Trajectoire] Création du graphique, datasets init:', datasets.length);
    this.chart = new this.ChartCtor(ctx, {
      type: 'bar',
      data: { labels: this.years.map(String), datasets },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        scales: {
          x: { stacked: true },
          y: { stacked: true, beginAtZero: true, title: { display: true, text: this.unitLabel } }
        },
        plugins: { legend: { display: true, position: 'top' } }
      }
    });
  }

  private hexToRgba(hex: string, alpha = 0.85) {
    const m = /^#?([a-f\d]{2})([a-f\d]{2})([a-f\d]{2})$/i.exec(hex)!;
    const r = parseInt(m[1], 16), g = parseInt(m[2], 16), b = parseInt(m[3], 16);
    return `rgba(${r}, ${g}, ${b}, ${alpha})`;
  }

  /** Met à jour datasets (et labels si relabel) sans détruire le chart. */
  private updateChartData(relabel = false): void {
    if (!this.chart) return;

    if (relabel || !this.chart.data.labels) this.chart.data.labels = this.years.map(String);

    const effReductions = this.getEffectiveReductionsByPoste();
    console.log('[Trajectoire] updateChartData', {
      postes: this.postes.length,
      labels: this.chart.data.labels,
      effReductions: Array.from(effReductions.entries())
    });

    if (!this.chart.data.datasets || this.chart.data.datasets.length !== this.postes.length) {
      this.chart.data.datasets = this.postes.map(p => {
        const color = POSTES_COLORS[p.id] || '#777';
        return {
          label: p.nom,
          data: [],
          backgroundColor: this.hexToRgba(color, 0.85),
          borderColor: color,
          borderWidth: 1.5,
          stack: 'emissions'
        };
      });
    }

    this.chart.data.datasets.forEach((ds: any, di: number) => {
      const p = this.postes[di];
      if (!p) {
        ds.data = [];
        return;
      }
      const color = POSTES_COLORS[p.id] || '#777';
      ds.label = p.nom;
      ds.backgroundColor = this.hexToRgba(color, 0.85);
      ds.borderColor = color;
      ds.borderWidth = 1.5;
      ds.stack = 'emissions';

      const targetPct = effReductions.get(p.id) ?? 0;
      const startVal  = this.getReferenceValue(p);
      const endVal    = startVal * (1 - targetPct / 100);
      const n = Math.max(1, this.years.length - 1);

      ds.data = this.years.map((_, i) => {
        const t = n > 0 ? i / n : 0;
        return startVal + (endVal - startVal) * t;
      });
    });

    if (this.chart.options?.scales?.y?.title) {
      this.chart.options.scales.y.title.text = this.unitLabel;
    }

    console.log('[Trajectoire] Datasets synchronisés:', this.chart.data.datasets);
    this.chart.update();
  }

  // ===== Export CSV / PDF =====
  exportCSV(): void {
    const modeSlug = this.isRelativeMode ? 'relative' : 'absolue';
    const header = [`Poste (${this.unitLabel})`, ...this.years.map(String), `Baisse ${this.startYear}-${this.endYear}`, 'Baisse annuelle'];
    const allRows = [...this.tableRows, this.totalRow];
    const rows = allRows.map(r => [
      r.label,
      ...r.values.map(v => v.toFixed(2)),
      `${r.dropBetweenPct}%`,
      `${r.annualRequiredPct.toFixed(2)}%`
    ]);
    const csv = [header, ...rows].map(r => r.join(',')).join('\n');
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `trajectoire_${modeSlug}_${this.startYear}-${this.endYear}.csv`;
    a.click();
    URL.revokeObjectURL(url);
  }

  /** PDF avec tableau + graphique (canvas converti en image) */
  exportPDF(): void {
    const doc = new jsPDF({ orientation: 'landscape', unit: 'pt', format: 'a4' });
    const margin = 40;
    const pageWidth  = doc.internal.pageSize.getWidth();
    const pageHeight = doc.internal.pageSize.getHeight();
    const modeLabel = this.isRelativeMode ? 'Valeur relative (par usager)' : 'Valeur absolue';

    // Titre
    doc.setFontSize(14);
    doc.text(
      `Trajectoire carbone ${this.startYear}-${this.endYear} — Objectif global ${this.reduction}% — ${modeLabel} (${this.unitLabel})`,
      margin,
      margin
    );

    // Tableau
    const head = [[
      `Poste (${this.unitLabel})`,
      ...this.years.map(String),
      `Baisse ${this.startYear}-${this.endYear}`,
      'Baisse annuelle'
    ]];

    const allRows = [...this.tableRows, this.totalRow];
    const body = allRows.map(r => [
      r.label,
      ...r.values.map(v => v.toFixed(2)),
      `${r.dropBetweenPct}%`,
      `${r.annualRequiredPct.toFixed(2)}%`
    ]);

    autoTable(doc, {
      head,
      body,
      startY: margin + 20,
      theme: 'grid',
      styles: { fontSize: 8, cellPadding: 3 },
      headStyles: { fillColor: [225, 239, 254], textColor: [15, 23, 42] },
      margin: { left: margin, right: margin }
    });

    // Graphique (canvas -> image)
    const canvas = document.getElementById('trajectory-chart') as HTMLCanvasElement | null;
    if (canvas) {
      try {
        const imgData = canvas.toDataURL('image/png', 1.0);

        const imgProps = (doc as any).getImageProperties
          ? (doc as any).getImageProperties(imgData)
          : { width: canvas.width, height: canvas.height };

        const maxWidth = pageWidth - margin * 2;
        const ratio = imgProps.height / imgProps.width;
        const imgWidth  = maxWidth;
        const imgHeight = imgWidth * ratio;

        const tableY = (doc as any).lastAutoTable?.finalY ?? (margin + 20);
        let y = tableY + 20;

        if (y + imgHeight + margin > pageHeight) {
          doc.addPage();
          y = margin;
        }

        doc.addImage(imgData, 'PNG', margin, y, imgWidth, imgHeight);
      } catch {
        // si problème de canvas (onglet masqué / CORS), on exporte sans le graphe
      }
    }

    doc.save(`trajectoire_${this.startYear}-${this.endYear}.pdf`);
  }
}
