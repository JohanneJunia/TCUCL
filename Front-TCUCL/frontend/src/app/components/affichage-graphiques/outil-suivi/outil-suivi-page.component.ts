import { AvertissementsCalculComponent } from '../../avertissements-calcul.component';
import { avertissementsSynthese, valeurCalculable, libelleTotalBilan } from '../../../services/synthese-eges.service';
import { Component, HostListener, ChangeDetectorRef, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, Router } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { OutilSuiviService, OutilSuiviData, OutilSuiviResponse } from '../../../services/outil-suivi.service';
import { UserService } from '../../../services/user.service';
import { AuthService } from '../../../services/auth.service';
import { ParamService } from '../../params/params.service';
import { AnneeService } from '../../../services/annee.service';
import { SyntheseEgesService } from '../../../services/synthese-eges.service';

interface Sector {
  label: string;
  value: number;
}

interface ScopePoste {
  label: string;
  value: number | null;
}

@Component({
  selector: 'app-outil-suivi',
  standalone: true,
  imports: [AvertissementsCalculComponent, CommonModule, FormsModule],
  templateUrl: './outil-suivi-page.component.html',
  styleUrls: ['./outil-suivi-page.component.scss']
})
export class OutilSuiviPageComponent implements OnInit {
  avertissementsCalcul: string[] = [];
  sourceBilan?: import('../../../services/synthese-eges.service').SyntheseEgesResult['sourceBilan'];
  dateValidation?: string | null;
  limitesBilan: string[] = [];
  scopesAjustes = false;
  /** Scopes ajustés aux secteurs recalculés (bilan réconcilié par secteur). */
  scopesSecteurs = false;
  referenceHistorique?: import('../../../services/synthese-eges.service').SyntheseEgesResult | null;
  libelleTotal=libelleTotalBilan;
  get bilanMixte(): boolean {return this.sourceBilan==='RECONCILIE'||this.sourceBilan==='CONSOLIDE_MIXTE';}
  get consolideMixte(): boolean {return this.sourceBilan==='CONSOLIDE_MIXTE';}
  get scopeReference(): boolean {return this.bilanMixte && (!!this.referenceHistorique || this.scopesSecteurs) && this.scopes.some(s => s.value !== null);}
  get ecartScopesReference(): number | null {
    return this.scopeReference && this.scopesTotal!=null ? this.total-this.scopesTotal : null;
  }
  private requeteSynthese = 0;
  constructor(
    private router: Router,
    private cdr: ChangeDetectorRef,
    private outilSuiviSrv: OutilSuiviService,
    private userService: UserService,
    private authService: AuthService,
    private paramService: ParamService,
    private syntheseService: SyntheseEgesService,
    private anneeService: AnneeService
  ) {}

  activeTab: 'trajectoire' | 'synthese' = 'trajectoire';
  private readonly route = inject(ActivatedRoute);
  
  // Données Synthèse EGES
  sectors: Sector[] = [];
  total: number = 0;
  scopes: ScopePoste[] = [];
  scopesTotal: number | null = 0;
  exportingExcel: boolean = false;
  exportingBegesPdf: boolean = false;
  syntheseExportError: string | null = null;
  lastSyntheseResult: import('../../../services/synthese-eges.service').SyntheseEgesResult | null = null;
  currentYear: number = new Date().getFullYear();
  consoEnergieFinale?: number;
  surfaceTotaleBatiments?: number;
  consoEnergieFinaleParM2?: number;
  intensiteCarboneParM2?: number;
  bilanCarboneTotalParM2?: number;
  bilanCarboneTotalParUsager?: number;
  effectifTotal?: number;
  indicateursParAn: Record<number, Record<string, number | null>> = {};

  syntheseYears: { label: string, value: number }[] = [];
  selectedSyntheseYear: number = 0;

  get syntheseYearRangeLabel(): string {
    const match = this.syntheseYears.find((year) => year.value === this.selectedSyntheseYear);
    if (match) {
      return match.label;
    }
    if (this.selectedSyntheseYear) {
      return `${this.selectedSyntheseYear - 1}-${this.selectedSyntheseYear}`;
    }
    const year = this.currentYear || new Date().getFullYear();
    return `${year - 1}-${year}`;
  }

  get syntheseTitle(): string {
    const name = (this.entiteName || '').trim() || 'votre établissement';
    return `Bilan des émissions de gaz à effet de serre, par poste, pour l'établissement ${name} sur l'année ${this.syntheseYearRangeLabel}`;
  }

  onSyntheseYearChange(year: number) {
      this.selectedSyntheseYear = year;
      this.fetchSynthese();
  }
  setTab(tab: 'trajectoire' | 'synthese') {
    this.activeTab = tab;
    if (tab === 'synthese') {
      this.fetchSynthese();
    }
  }

  useMockData = false;
  warnings: string[] = [];
  issuesByYear: Record<number, string[]> = {};
  get referenceSuggeree(): number | null { return this.lastPayload?.referenceSuggeree ?? null; }
  etatAnnee(year:number):string {
    return ({SANS_DONNEES:'Sans données exploitables',ANOMALIE:'Anomalie de calcul',INCOMPLET:'Données partielles',EXPLOITABLE:'Exploitable'} as Record<string,string>)[this.lastPayload?.etatsParAn?.[year] ?? ''] ?? 'À examiner';
  }
  get nbSansDonnees():number {return this.getIssuesList().filter(i=>this.etatAnnee(i.year)==='Sans données exploitables').length;}
  get provenanceIndicateurs(): Record<number,string> {return this.useMockData ? {} : (this.lastPayload?.provenanceIndicateurs ?? {});}

  get hasIssues(): boolean {
    return Object.keys(this.issuesByYear || {}).some(k => (this.issuesByYear[Number(k)] || []).length > 0);
  }

  getIssuesList(): { year: number; issues: string[] }[] {
    if (!this.issuesByYear) return [];
    return Object.entries(this.issuesByYear)
      .map(([y, list]) => ({ year: Number(y), issues: list }))
      .filter(item => item.issues && item.issues.length > 0)
      .sort((a, b) => a.year - b.year);
  }

  getYearIssue(year: number): string | null {
    const list = this.issuesByYear?.[year];
    return (list && list.length > 0) ? list.join(' ; ') : null;
  }

  private lastPayload: OutilSuiviResponse | null = null;
  isSuperAdmin = false;
  entiteName = '';
  selectedEntiteId = 0;
  entites: { id: number; nom: string }[] = [];

  // =============================================================
  // Navigation
  // =============================================================
  goHome() {
    this.router.navigate(['/dashboard']);
  }

  // =============================================================
  // Données - Graphique 1 (années, objectif, réalisé)
  // =============================================================
  // TODO BACKEND: Remplacer les tableaux years/objectif/realise par des données API.
  // - Endpoint attendu: GET /emissions/usager?etablissement={id}
  // - Réponse: { years: number[], objectif: number[], realise: (number|null)[] }
  // - Gérer des trous (réalisé manquant) côté front (déjà fait)

  // === Graphique 1: années + objectifs/réalisés ===
  years: number[] = [];
  objectif: number[] = [];
  realise: number[] = [];
  diff: string[] = []; // calculé une fois les données chargées

  private authHeaders(token: string) {
    return token ? { Authorization: `Bearer ${token}` } : {};
  }

  onEntiteChange(entiteId?: number) {
    if (typeof entiteId === 'number') {
      this.selectedEntiteId = entiteId;
      const found = this.entites.find(e => e.id === entiteId);
      this.entiteName = found?.nom ?? this.entiteName;
    }
    this.loadAllFromService();
    this.fetchSynthese();
  }

  private loadEntites(token: string) {
    const headers = this.authHeaders(token);
    this.paramService.getAllEntiteNomId(headers).subscribe({
      next: (list) => {
        const filtered = (list ?? []).filter(e => {
          const nom = (e.nom || '').toLowerCase();
          return nom !== 'global_default' && !nom.includes('superadmin');
        });
        this.entites = [{ id: 0, nom: 'Toutes les entités (global)' }, ...filtered];
        const found = this.entites.find(e => e.id === this.selectedEntiteId);
        if (!found) {
          this.selectedEntiteId = 0;
          this.entiteName = 'Toutes les entités (global)';
        } else {
          this.entiteName = found.nom;
        }
        this.loadAllFromService();
        this.fetchSynthese();
      },
      error: _ => {
        this.warnings = ['Impossible de charger la liste des entités'];
      }
    });
  }

  // =============================================================
  // Survol & Tooltip (graphique 1)
  // =============================================================
  hoverBar: number|null = null;
  // Tooltip HTML overlay (au-dessus de tout, y compris le titre)
  tooltipPageX = 0;
  tooltipPageY = 0;
  onEnterBar(index: number) { this.hoverBar = index; }
  onLeaveBar() { this.hoverBar = null; }
  onMoveBar(event: MouseEvent, index: number) {
    this.hoverBar = index;
    this.tooltipPageX = event.pageX;
    this.tooltipPageY = event.pageY;
  }

  // =============================================================
  // Mise en page commune (graphiques 1 & global)
  // =============================================================
  barWidth = 30;
  barSpacing = 60;
  margin = 60;
  // svgWidth s'adapte au nombre d'années (robuste si 0)
  get svgWidth(): number { const span = Math.max(0, this.years.length - 1); return this.margin * 2 + span * this.barSpacing; }
  getX(index: number): number { return this.margin + index * this.barSpacing; }

  // =============================================================
  // Échelle Y sécurisée (graphique 1)
  // =============================================================
  // Ignore les valeurs NaN et manquantes pour calculer le max et l'échelle.
  getHeight(value: number): number {
    const numbers: number[] = [...this.objectif, ...this.realise].filter(v => this.isValidNumber(v)) as number[];
    const maximum = numbers.length ? Math.max(...numbers) : 1;
    return value > 0 ? (value / maximum) * 200 : 0;
  }
  getY(value: number): number { return 250 - this.getHeight(value); }

  // Utilitaires simples
  getMin(a: number, b: number): number { return a < b ? a : b; }
  max(a: number, b: number): number { return a > b ? a : b; }
  isValidNumber(n: any): boolean {
    if (n === null || n === undefined || n === '') return false;
    const val = Number(n);
    return !isNaN(val) && isFinite(val);
  }

  // =============================================================
  // Helpers - Graphique 1 (gestion des trous, labels, couleurs)
  // =============================================================
  getColor(diff: number): string { if (diff > 0) return '#e74c3c'; if (diff < 0) return '#27ae60'; return '#999'; }
  getHoverCenterX(): number { const i = this.hoverBar ?? 0; return this.getX(i) + this.barWidth / 2; }
  getHoverTopY(): number { const i = this.hoverBar ?? 0; const top = this.yearTop(i); return this.getY(top ?? 0); }
  getTooltipX(): number {
    const cx = this.getHoverCenterX();
    const nearLeft = cx < this.margin + this.barSpacing;
    const nearRight = cx > this.svgWidth - this.margin - this.barSpacing;
    const offset = nearLeft ? this.barSpacing : (nearRight ? -this.barSpacing : 0);
    return cx + offset;
  }
  getTooltipYear(): number { const i = this.hoverBar ?? 0; return this.years[i]; }
  getTooltipRealise(): string | number { const i = this.hoverBar ?? 0; const v = this.getYearRea(i); return v !== null ? v : '-'; }
  getTooltipObjectif(): string | number { const i = this.hoverBar ?? 0; const v = this.getYearObj(i); return v !== null ? v : '-'; }

  // Helpers valeurs/états par année
  getYearObj(i: number): number | null { const v = this.objectif[i]; return this.isValidNumber(v) ? (v as number) : null; }
  getYearRea(i: number): number | null { const v = this.realise[i]; return this.isValidNumber(v) ? (v as number) : null; }
  hasBoth(i: number): boolean { return this.getYearObj(i) !== null && this.getYearRea(i) !== null; }
  greater(i: number): boolean { const o = this.getYearObj(i); const r = this.getYearRea(i); return o !== null && r !== null && r > o; }
  less(i: number): boolean { const o = this.getYearObj(i); const r = this.getYearRea(i); return o !== null && r !== null && r < o; }

  // Base de la barre grise (objectif si réalisé absent; min(obj,rea) sinon)
  baseValue(i: number): number {
    const o = this.getYearObj(i); const r = this.getYearRea(i);
    if (o === null && r === null) return 0;
    if (o !== null && r === null) return o;
    if (o === null && r !== null) return r; // fallback extrême
    return r! < o! ? r! : o!;
  }
  // Position du haut de la pile pour placer le label nombre
  yearTop(i: number): number | null {
    const o = this.getYearObj(i); const r = this.getYearRea(i);
    if (o === null && r === null) return null;
    if (o !== null && r === null) return o;
    if (o === null && r !== null) return r;
    return this.max(o!, r!);
  }
  // Valeur à afficher (réalisé si dispo, sinon objectif)
  yearLabelValue(i: number): number | null { const r = this.getYearRea(i); if (r !== null) return r; const o = this.getYearObj(i); return o !== null ? o : null; }
  // Pourcentage signé
  getYearDiffText(i: number): string {
    const o = this.getYearObj(i); const r = this.getYearRea(i);
    if (o === null || r === null || o === 0) return '-';
    const pct = Math.round(((r - o) / o) * 100);
    if (pct > 0) return `+${pct}%`; if (pct < 0) return `${pct}%`; return '0%';
  }

  // =============================================================
  // Graphique 2 (Objectif vs Réalisé par poste) - Données & Layout
  // =============================================================
  // TODO BACKEND: Alimenter postesObjectifParAn et postesRealiseParAn via API
  // - Endpoint: GET /emissions/postes?annee={year}&etablissement={id}
  // - Réponse: { postes: string[], objectif: number[], realise: number[] }

  // ==========================
  // Graphique 2: comparaison par poste (objectif vs réalisé) pour une année
  // ==========================
  // Liste des postes (chargée via API)
  postes: string[] = [];
  
  // Couleurs pour les postes dans le menu déroulant
  private POSTES_COLORS: Record<string, string> = {
    'energie': '#E69F00',                // orange
    'autres-deplacements': '#56B4E9',   // sky blue
    'numerique': '#009E73',             // bluish green
    'batiments': '#F0E442',             // yellow
    'mobilite-dom-tram': '#0072B2',     // blue
    'dechets': '#D55E00',               // vermillion
    'achats': '#CC79A7',                // reddish purple
    'autres-immobilisations': '#000000',// black
    'emissions-fugitives': '#999999'    // neutral gray
  };
  
  // Retourne la couleur d'un poste basée sur son nom
  getPosteColor(posteName: string): string {
    // Normalisation du nom pour correspondre aux clés du mapping
    const normalized = posteName.toLowerCase()
      .replace(/é|è|ê/g, 'e')
      .replace(/à|â/g, 'a')
      .replace(/ç/g, 'c')
      .replace(/[^a-z0-9]/g, '-')
      .replace(/-+/g, '-')
      .replace(/^-|-$/g, '');
    
    // Mapping des noms affichés vers les clés
    const mapping: Record<string, string> = {
      'emissions-fugitives': 'emissions-fugitives',
      'energie': 'energie',
      'deplacements-france': 'mobilite-dom-tram',
      'deplacements-internationaux': 'autres-deplacements',
      'batiments-mobilier-et-parkings': 'batiments',
      'numerique': 'numerique',
      'autres-immobilisations': 'autres-immobilisations',
      'achats-et-restauration': 'achats',
      'dechets': 'dechets'
    };
    
    const key = mapping[normalized] || normalized;
    return this.POSTES_COLORS[key] || '#ccc';
  }
  // TODO BACKEND: remplacer ces données d'exemple par des valeurs par année
  postesObjectifParAn: Record<number, number[]> = {};
  postesRealiseParAn: Record<number, number[]> = {};

  selectedYearForPostes: number | null = null;

  // Mise à l'échelle verticale
  postesBarWidth = 14; // largeur d'une barre individuelle
  postesGroupGap = 10; // espace entre les 2 barres d'un même poste
  postesItemSpacing = 90; // espace entre postes
  postesMargin = 60;
  get postesSvgWidth(): number { return this.postesMargin * 2 + (this.postes.length - 1) * this.postesItemSpacing; }
  getPostX(index: number): number { return this.postesMargin + index * this.postesItemSpacing; }
  getPostesMaxForYear(year: number): number {
    const o = this.postesObjectifParAn[year] ?? []; const r = this.postesRealiseParAn[year] ?? [];
    const merged = [...o, ...r].filter(v => typeof v === 'number' && isFinite(v));
    return merged.length ? Math.max(...merged) : 0;
  }
  getPostHeight(value: number, year: number): number { const maxV = this.getPostesMaxForYear(year) || 1; return value > 0 ? (value / maxV) * 180 : 0; }
  getPostY(value: number, year: number): number { return 280 - this.getPostHeight(value, year); }

  // ===== Graphique 2 (barres horizontales) =====
  // Mise en page: labels à gauche, barres horizontales duo (objectif bleu / réalisé orange)
  postesLeftLabelWidth = 180;
  postesTopMargin = 24;
  postesBottomMargin = 24;
  postesRowHeight = 46;
  postesBarHeight = 12;
  postesBarsGap = 6;
  postesRightMargin = 90;
  get postesHChartWidth(): number { return Math.min(920, this.postesLeftLabelWidth + 660 + this.postesRightMargin); }
  get postesHChartHeight(): number { return this.postesTopMargin + this.postesBottomMargin + this.postes.length * this.postesRowHeight; }
  get postesUsableWidth(): number { return this.postesHChartWidth - this.postesLeftLabelWidth - this.postesRightMargin; }
  getPostBarX(): number { return this.postesLeftLabelWidth; }
  getPostBarWidth(value: number, year: number): number {
    const maxV = this.getPostesMaxForYear(year) || 1;
    const raw = value > 0 ? (value / maxV) * this.postesUsableWidth : 0;
    return Math.max(0, Math.min(this.postesUsableWidth, raw));
  }
  getPostGroupY(index: number): number { return this.postesTopMargin + index * this.postesRowHeight + this.postesRowHeight / 2; }
  getPostObjBarY(index: number): number { return this.getPostGroupY(index) - (this.postesBarsGap / 2) - this.postesBarHeight; }
  getPostReaBarY(index: number): number { return this.getPostGroupY(index) + (this.postesBarsGap / 2); }
  getPostDiffColor(obj: number | null, rea: number | null): string {
    if (!this.isValidNumber(obj) || !this.isValidNumber(rea)) return '#999';
    return (rea as number) - (obj as number) > 0 ? '#e74c3c' : ((rea as number) - (obj as number) < 0 ? '#27ae60' : '#999');
  }
  getPostDiffPct(obj: number | null, rea: number | null): string {
    if (!this.isValidNumber(obj) || !this.isValidNumber(rea) || obj === 0) return '-';
    const pct = Math.round((((rea as number) - (obj as number)) / (obj as number)) * 100);
    if (pct > 0) return `+${pct}%`;
    if (pct < 0) return `${pct}%`;
    return '0%';
  }
  getBarEndX(value: number, year: number): number { return this.getPostBarX() + this.getPostBarWidth(value, year); }
  getValueLabelX(value: number, year: number): number { const end = this.getBarEndX(value, year) + 6; return Math.min(end, this.postesHChartWidth - 8); }

  // =============================================================
  // Graphique 4 (Comparaison Réalisés multiples années par poste) - Layout & helpers
  // =============================================================
  // Années sélectionnées pour comparaisons (renseignées après chargement)
  compareYears: number[] = [];
  // Mode de calcul des pourcentages: vs moyenne des années sélectionnées ou vs première année
  comp4PercentMode: 'vs_mean' | 'vs_first' = 'vs_mean';
  // Sélection multi-postes (afficher 1, 2, tous, etc.)
  comp4PostesMenuOpen = false;
  selectedPosteIndexes: number[] = []; // vide => tous, sinon liste des index sélectionnés
  toggleComp4PostesMenu() { this.comp4PostesMenuOpen = !this.comp4PostesMenuOpen; }
  closeComp4PostesMenu() { this.comp4PostesMenuOpen = false; }
  isPosteSelected(index: number): boolean {
    return this.selectedPosteIndexes.length === 0 || this.selectedPosteIndexes.includes(index);
  }
  togglePoste(index: number) {
    const pos = this.selectedPosteIndexes.indexOf(index);
    if (pos >= 0) {
      this.selectedPosteIndexes.splice(pos, 1);
    } else {
      this.selectedPosteIndexes.push(index);
      this.selectedPosteIndexes.sort((a, b) => a - b);
    }
  }
  selectAllPostes() {
    this.selectedPosteIndexes = [];
  }
  get comp4VisiblePosteIndexes(): number[] {
    if (this.selectedPosteIndexes.length === 0) return this.postes.map((_, i) => i);
    return this.selectedPosteIndexes;
  }
  get comp4VisiblePostesCount(): number {
    return this.comp4VisiblePosteIndexes.length;
  }
  compareMenuOpen = false;
  toggleCompareMenu() { this.compareMenuOpen = !this.compareMenuOpen; }
  closeCompareMenu() { this.compareMenuOpen = false; }
  // Fermer les menus si clic en dehors (écoute sur tout le document)
  @HostListener('document:click', ['$event'])
  onDocumentClick(event: MouseEvent) {
    const target = event.target as HTMLElement;
    // Ne pas fermer si on clique dans les menus ou sur les boutons
    if (target.closest('.year-select-dropdown') || target.closest('.year-select-btn') ||
        target.closest('.dropdown') || target.closest('.icon-btn') || target.closest('.card-actions')) {
      return;
    }
    // Fermer les menus de sélection
    if (this.compareMenuOpen) this.closeCompareMenu();
    if (this.comp4PostesMenuOpen) this.closeComp4PostesMenu();
    // Fermer les menus de téléchargement
    this.closeMenus();
  }
  anneeComparable(year: number): boolean {
    return (this.postesRealiseParAn[year] ?? []).some(v => typeof v === 'number' && Number.isFinite(v));
  }
  toggleCompareYear(year: number) {
    const y = Number(year);
    const idx = this.compareYears.indexOf(y);
    let newYears = [...this.compareYears];
    if (idx >= 0) {
      newYears.splice(idx, 1);
    } else if (this.anneeComparable(y)) {
      newYears.push(y);
      newYears.sort((a, b) => a - b);
    }
    this.compareYears = newYears;
    this.cdr.detectChanges();
  }

  isYearSelected(year: number): boolean { return this.compareYears.includes(Number(year)); }

  // Palette de couleurs pour différencier les années
  private colorPalette = ['#329dd5', '#f39c12', '#8e44ad', '#16a085', '#e74c3c', '#3498db', '#f1c40f', '#9b59b6', '#1abc9c', '#e67e22'];
  getYearColor(year: number): string {
    const idx = this.compareYears.indexOf(Number(year));
    return idx >= 0 ? this.colorPalette[idx % this.colorPalette.length] : '#999';
  }

  // Graphique 4: barres groupées empilées verticalement
  comp4LeftLabelWidth = 200;
  comp4TopMargin = 30;
  comp4BottomMargin = 30;
  comp4BarHeight = 16; // Hauteur d'une barre individuelle
  comp4YearGap = 8; // Espace entre les années dans un même poste
  comp4PosteGap = 12; // Espace entre les postes
  comp4RightMargin = 80;
  
  get comp4ChartWidth(): number { return Math.min(1000, this.comp4LeftLabelWidth + 700 + this.comp4RightMargin); }
  get comp4UsableWidth(): number { return this.comp4ChartWidth - this.comp4LeftLabelWidth - this.comp4RightMargin; }
  get comp4BarStartX(): number { return this.comp4LeftLabelWidth; }
  
  // Hauteur d'un poste = (nombre années * (hauteur barre + gap)) - gap final
  get comp4PosteHeight(): number {
    if (this.compareYears.length === 0) return 20;
    return this.compareYears.length * (this.comp4BarHeight + this.comp4YearGap) - this.comp4YearGap;
  }
  
  get comp4ChartHeight(): number {
    const visibleCount = this.comp4VisiblePosteIndexes.length;
    return this.comp4TopMargin + this.comp4BottomMargin + 
           (visibleCount * (this.comp4PosteHeight + this.comp4PosteGap)) - this.comp4PosteGap;
  }
  
  // Y de départ d'un poste (utilise l'index visible, pas l'index original)
  comp4PosteY(visibleIndex: number): number {
    return this.comp4TopMargin + visibleIndex * (this.comp4PosteHeight + this.comp4PosteGap);
  }
  
  // Y d'une barre spécifique dans un poste
  comp4BarY(visibleIndex: number, yearIndex: number): number {
    return this.comp4PosteY(visibleIndex) + yearIndex * (this.comp4BarHeight + this.comp4YearGap);
  }
  
  // Largeur max sur toutes les années sélectionnées
  getComp4Max(): number {
    const all: number[] = [];
    this.compareYears.forEach(y => {
      const vals = this.postesRealiseParAn[y] ?? [];
      vals.forEach(v => { if (typeof v === 'number' && isFinite(v) && v > 0) all.push(v); });
    });
    return all.length ? Math.max(...all) : 1;
  }
  
  comp4BarWidth(value: number): number {
    const maxV = this.getComp4Max();
    if (!maxV || value <= 0) return 0;
    const w = (value / maxV) * this.comp4UsableWidth;
    return Math.min(w, this.comp4UsableWidth);
  }
  
  comp4ValueX(value: number): number {
    const end = this.comp4BarStartX + this.comp4BarWidth(value) + 8;
    return Math.min(end, this.comp4ChartWidth - 10);
  }
  
  // Moyenne des valeurs réalisées sur les années sélectionnées (poste donné)
  private comp4Mean(posteIndex: number): number | null {
    const values: number[] = this.compareYears
      .map(y => this.postesRealiseParAn[y]?.[posteIndex])
      .filter(v => typeof v === 'number' && isFinite(v as number)) as number[];
    if (!values.length) return null;
    return values.reduce((a, b) => a + b, 0) / values.length;
  }
  // Pourcentage selon le mode sélectionné
  comp4DiffPct(year: number, posteIndex: number): string {
    const current = this.postesRealiseParAn[year]?.[posteIndex];
    if (!this.isValidNumber(current)) return '-';
    
    let ref: number | null = null;
    if (this.comp4PercentMode === 'vs_first') {
      if (this.compareYears.length < 2 || this.compareYears[0] === year) return '-';
      ref = this.postesRealiseParAn[this.compareYears[0]]?.[posteIndex] as number;
    } else {
      // vs_mean: moyenne des années sélectionnées (incluant l'année courante)
      ref = this.comp4Mean(posteIndex);
    }
    
    if (!this.isValidNumber(ref) || ref === 0) return '-';
    const pct = Math.round((((current as number) - (ref as number)) / (ref as number)) * 100);
    if (pct > 0) return `+${pct}%`; if (pct < 0) return `${pct}%`; return '0%';
  }
  
  comp4DiffColor(year: number, posteIndex: number): string {
    const val = this.comp4DiffPct(year, posteIndex);
    if (val === '-' || val === '0%') return '#999';
    return val.startsWith('+') ? '#e74c3c' : '#27ae60';
  }

  // =============================================================
  // Graphique global (tonnes CO2) - Données, échelle & tooltip
  // =============================================================
  // TODO BACKEND: Remplacer globalTotals par une série API de totaux annuels en tCO2
  // - Endpoint: GET /emissions/globales?etablissement={id}
  // - Réponse: { years: number[], totals: number[] }
  // - La ligne de référence se place sur la première année retournée

  // Réduction hauteur premier graphique (visuel plus compact en haut à gauche)
  firstChartHeight = 300;
  // ===== Graphique global (tonnes CO2) =====
  globalTotals: number[] = [];
  get globalRef(): number { return this.globalTotals[0] ?? 0; }
  isValidGlobal(n: number): boolean { return typeof n === 'number' && isFinite(n) && n >= 0; }
  getGlobalNumbers(): number[] { return this.globalTotals.filter(v => this.isValidGlobal(v)); }
  get globalMax(): number { const list = this.getGlobalNumbers(); return list.length ? Math.max(...list, this.globalRef) : this.globalRef || 1; }
  getGlobalHeight(value: number): number { return value > 0 ? (value / this.globalMax) * 200 : 0; }
  getGlobalY(value: number): number { return 250 - this.getGlobalHeight(value); }
  getGlobalDiffPct(index: number): string {
    const v = this.globalTotals[index]; const ref = this.globalRef;
    if (!this.isValidGlobal(v) || !this.isValidGlobal(ref) || ref === 0) return '-';
    const pct = Math.round(((v - ref) / ref) * 100);
    if (pct > 0) return `+${pct}%`; if (pct < 0) return `${pct}%`; return '0%';
  }
  getGlobalDiffColor(index: number): string {
    const v = this.globalTotals[index]; const ref = this.globalRef;
    if (!this.isValidGlobal(v) || !this.isValidGlobal(ref) || ref === 0) return '#999';
    return v - ref > 0 ? '#e74c3c' : (v - ref < 0 ? '#27ae60' : '#999');
  }

  // Survol/tooltip pour graphique global (tCO2)
  hoverGlobalIndex: number|null = null;
  onEnterGlobal(index: number) { this.hoverGlobalIndex = index; }
  onLeaveGlobal() { this.hoverGlobalIndex = null; }
  onMoveGlobal(event: MouseEvent, index: number) { this.hoverGlobalIndex = index; this.tooltipPageX = event.pageX; this.tooltipPageY = event.pageY; }
  getTooltipYearGlobal(): number { const i = this.hoverGlobalIndex ?? 0; return this.years[i]; }
  getTooltipGlobalTotal(): string | number { const i = this.hoverGlobalIndex ?? 0; const v = this.globalTotals[i]; return this.isValidGlobal(v) ? v : '-'; }
  getTooltipGlobalDiff(): string {  const i = this.hoverGlobalIndex ?? 0; return this.getGlobalDiffPct(i); }

  // =============================================================
  // Initialisation (mock de scénarios pour graphiques 2/3)
  // =============================================================
  // TODO BACKEND: Remplacer par un chargement initial (resolver ou ngOnInit avec service HTTP)
  ngOnInit(): void {
    // Lien direct vers la synthèse (dont l'ancienne adresse /synthese-eges).
    if (this.route.snapshot.queryParamMap.get('onglet') === 'synthese') this.activeTab = 'synthese';
    const token = this.authService.getToken();
    this.isSuperAdmin = this.userService.isSuperAdmin();
    this.entiteName = this.userService.entite();
    this.selectedEntiteId = Number(this.userService.entiteId());
    
    // Init data Synthèse
    this.currentYear = this.anneeService.getCurrentAcademicYear();
    this.selectedSyntheseYear = this.currentYear;
    
    // Génération des années (similaire au Dashboard: 2018 -> année courante)
    this.syntheseYears = Array.from({ length: this.currentYear - 2018 }, (_, i) => {
      const end = this.currentYear - i;
      const start = end - 1;
      return { label: `${start}-${end}`, value: end };
    });

    this.loadSectors();
    this.loadScopes();

    if (!token) {
      this.router.navigate(['/login']);
      return;
    }

    if (this.isSuperAdmin) {
      this.loadEntites(token);
    } else {
      if (!this.selectedEntiteId) {
        this.router.navigate(['/login']);
        return;
      }
      this.loadAllFromService();
      this.fetchSynthese();
    }
  }

  loadSectors(): void {
    this.sectors = [
      { label: 'Emissions fugitives', value: 0 },
      { label: 'Energie', value: 0 },
      { label: 'Déplacements domicile - travail', value: 0 },
      { label: 'Autres déplacements France', value: 0 },
      { label: 'Déplacements internationaux', value: 0 },
      { label: 'Bâtiments, mobilier et parkings', value: 0 },
      { label: 'Numérique', value: 0 },
      { label: 'Autres immobilisations', value: 0 },
      { label: 'Achats', value: 0 },
      { label: 'Déchets', value: 0 }
    ];
    this.total = this.sectors.reduce((sum, s) => sum + s.value, 0);
  }

  loadScopes(): void {
    this.scopes = [
      { label: 'Emissions directes des sources fixes de combustion', value: 0 },
      { label: 'Emissions directes des sources mobiles à moteur thermique', value: 0 },
      { label: 'Emissions directes des procédés hors énergie', value: 0 },
      { label: 'Emissions directes fugitives', value: 0 },
      { label: 'Emissions issues de la biomasse (sols et forêts)', value: 0 },
      { label: 'Emissions indirectes liées à la consommation d\'électricité', value: 0 },
      { label: 'Emissions indirectes liées à la consommation de vapeur, chaleur, froid', value: 0 },
      { label: 'Emissions liées à l\'énergie non incluse dans les catégories « émissions directes de GES » et « émissions de GES à énergie indirectes »', value: 0 },
      { label: 'Achats de produits ou services', value: 0 },
      { label: 'Immobilisations de biens', value: 0 },
      { label: 'Déchets', value: 0 },
      { label: 'Transport de marchandise amont', value: 0 },
      { label: 'Déplacements professionnels', value: 0 },
      { label: 'Actifs en leasing amont', value: 0 },
      { label: 'Investissements', value: 0 },
      { label: 'Transport de visiteurs et de clients', value: 0 },
      { label: 'Transport de marchandise aval', value: 0 },
      { label: 'Utilisation des produits vendus', value: 0 },
      { label: 'Fin de vie des produits vendus', value: 0 },
      { label: 'Franchise aval', value: 0 },
      { label: 'Leasing aval', value: 0 },
      { label: 'Déplacements domicile travail', value: 0 },
      { label: 'Autres émissions indirectes', value: 0 }
    ];
    this.scopesTotal = this.scopes.reduce((sum, s) => sum + (s.value ?? 0), 0);
  }

  fetchSynthese(): void {
    const entiteToUse = this.selectedEntiteId;
    if (entiteToUse === undefined || entiteToUse === null) return;
    const annee = this.selectedSyntheseYear;
    const requete = ++this.requeteSynthese;
    this.lastSyntheseResult = null; this.sourceBilan=undefined;this.referenceHistorique=null;this.scopesAjustes=false;this.scopesSecteurs=false;this.limitesBilan=[];this.dateValidation=null;
    this.avertissementsCalcul = ['Chargement de la synthèse.'];

    if (entiteToUse === 0) {
      this.syntheseService
        .getSyntheseConsolidee(this.selectedSyntheseYear)
        ?.subscribe({
          next: res => {
            if (requete !== this.requeteSynthese || annee !== this.selectedSyntheseYear) return;
            if (res?.totalParPoste) {
              this.applySyntheseResult(res.totalParPoste);
            }
          },
          error: err => { if (requete === this.requeteSynthese) this.avertissementsCalcul = ['Synthèse indisponible.']; console.error('Erreur récupération synthèse consolidée', err); }
        });
      return;
    }

    this.syntheseService
      .getSynthese(entiteToUse, this.selectedSyntheseYear)
      ?.subscribe({
        next: res => { if (requete === this.requeteSynthese) this.applySyntheseResult(res); },
        error: err => { if (requete === this.requeteSynthese) this.avertissementsCalcul = ['Synthèse indisponible.']; console.error('Erreur récupération synthèse', err); }
      });
  }

  private applySyntheseResult(res: import('../../../services/synthese-eges.service').SyntheseEgesResult): void {
    this.lastSyntheseResult = res;
    this.avertissementsCalcul = avertissementsSynthese(res);
          this.sourceBilan=res.sourceBilan; this.dateValidation=res.dateValidationReconciliation;
          this.limitesBilan=res.limitesBilan??[]; this.referenceHistorique=res.referenceHistorique;
          this.scopesSecteurs=!!res.scopesAjustes;
          this.scopesAjustes=!this.scopesSecteurs && res.totalScopeAjuste!=null && res.dechetScopeAjuste!=null;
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

    this.sectors.forEach(s => {
      const val = mapping[s.label];
      s.value = valeurCalculable(val);
    });
    this.total = this.sectors.reduce((sum, s) => sum + s.value, 0);

    const scopeRes=res.scopesAjustes??this.referenceHistorique??res;
          const scopesMapping: Record<string, number | null | undefined> = {
      'Emissions directes des sources fixes de combustion': scopeRes.emissionDirecteCombustion,
      'Emissions directes des sources mobiles à moteur thermique': scopeRes.emissionDirecteMoteurThermique,
      'Emissions directes des procédés hors énergie': scopeRes.emissionDirecteHorsEnergie,
      'Emissions directes fugitives': scopeRes.emissionDirecteFugitives,
      'Emissions issues de la biomasse (sols et forêts)': scopeRes.emissionBiomasse,
      "Emissions indirectes liées à la consommation d'électricité": scopeRes.emissionIndirecteConsoElec,
      'Emissions indirectes liées à la consommation de vapeur, chaleur, froid': scopeRes.emissionIndirecteConsoVapeurChaleurFroid,
      "Emissions liées à l'énergie non incluse dans les catégories « émissions directes de GES » et « émissions de GES à énergie indirectes »": scopeRes.emissionNonIncluseDansDirectOuIndirecte,
      'Achats de produits ou services': scopeRes.achatProduitOuService,
      'Immobilisations de biens': scopeRes.immobilisationBien,
      'Déchets': this.scopesAjustes ? res.dechetScopeAjuste : scopeRes.dechet,
      'Transport de marchandise amont': scopeRes.transportMarchandiseAmont,
      'Déplacements professionnels': scopeRes.deplacementProfessionnel,
      'Actifs en leasing amont': scopeRes.leasingAmont,
      'Investissements': scopeRes.investissement,
      'Transport de visiteurs et de clients': scopeRes.transportVisiteursClients,
      'Transport de marchandise aval': scopeRes.transportMarchandiseAval,
      'Utilisation des produits vendus': scopeRes.utilisationProduitVendu,
      'Fin de vie des produits vendus': scopeRes.finVieProduitVendu,
      'Franchise aval': scopeRes.franchiseAval,
      'Leasing aval': scopeRes.leasingAval,
      'Déplacements domicile travail': scopeRes.deplacementDomicileTravail,
      'Autres émissions indirectes': scopeRes.autreEmissionIndirecte
    };

    this.scopes.forEach(sc => {
      const val = scopesMapping[sc.label];
      sc.value = (scopeRes.bilanHistorique || this.bilanMixte) && (val == null || !Number.isFinite(val)) ? null : valeurCalculable(val);
    });

    this.total = valeurCalculable(res.bilanCarboneTotalGlobal);
    this.scopesTotal = this.scopesAjustes ? res.totalScopeAjuste! : (scopeRes.bilanHistorique || this.bilanMixte) && scopeRes.bilanCarboneTotalScope == null ? null : valeurCalculable(scopeRes.bilanCarboneTotalScope);
    this.consoEnergieFinale = res.consoEnergieFinale ?? undefined;
    this.surfaceTotaleBatiments = res.surfaceTotaleBatiments != null ? Number(res.surfaceTotaleBatiments) : undefined;
    this.consoEnergieFinaleParM2 = res.consoEnergieFinaleParM2 != null ? Number(res.consoEnergieFinaleParM2) : undefined;
    this.intensiteCarboneParM2 = res.intensiteCarboneParM2 != null ? Number(res.intensiteCarboneParM2) : undefined;
    this.bilanCarboneTotalParM2 = res.bilanCarboneTotalParM2 != null ? Number(res.bilanCarboneTotalParM2) : undefined;
    this.bilanCarboneTotalParUsager = res.bilanCarboneTotalParUsager != null ? Number(res.bilanCarboneTotalParUsager) : undefined;
    this.effectifTotal = res.effectifTotal != null ? Number(res.effectifTotal) : undefined;
  }

  // (Supprimé) Ancien loader de mocks — les données proviennent désormais uniquement du service/API
  private applyData(dataset: OutilSuiviData | null) {
    if (!dataset) {
      this.years = [];
      this.objectif = [];
      this.realise = [];
      this.diff = [];
      this.postes = [];
      this.postesObjectifParAn = {} as any;
      this.postesRealiseParAn = {} as any;
      this.globalTotals = [];
      this.indicateursParAn = {};
      this.selectedYearForPostes = null;
      this.compareYears = [];
      this.cdr.detectChanges();
      return;
    }

    const data = dataset;
    this.years = (data.years ?? []).map(y => Number(y)); // Force conversion number
    this.objectif = data.objectif as any;
    this.realise = data.realise as any;
    this.diff = this.years.map((_, i) => this.getYearDiffText(i));

    this.postes = data.postes ?? [];
    this.postesObjectifParAn = (data.postesObjectifParAn ?? {}) as any;
    this.postesRealiseParAn = (data.postesRealiseParAn ?? {}) as any;
    if (this.years.length > 0) {
      const comparables=this.years.filter(y=>this.anneeComparable(y));
      const exploitables=comparables.filter(y=>this.useMockData || this.lastPayload?.etatsParAn?.[y]==='EXPLOITABLE');
      const choix=exploitables.length?exploitables:comparables;
      this.selectedYearForPostes = choix[choix.length-1] ?? this.years[0];
      this.compareYears = choix.length>1?[choix[0],choix[choix.length-1]]:choix;
    } else {
      this.selectedYearForPostes = null;
      this.compareYears = [];
    }

    this.globalTotals = (data.globalTotals ?? []) as any;
    this.indicateursParAn = (data.indicateursParAn ?? {}) as any;
    this.cdr.detectChanges();
  }

  getIndicateurVal(year: number, key: string): number | null {
    const val = this.indicateursParAn?.[year]?.[key];
    return (val !== undefined && val !== null && isFinite(val) && (key === 'surfaceTotaleBatiments' ? val > 0 : val >= 0)) ? Number(val) : null;
  }

  onToggleMock(useMock: boolean) {
    this.useMockData = useMock;
    const source = this.useMockData
      ? this.lastPayload?.mock ?? null
      : (this.lastPayload?.real ?? this.lastPayload?.mock ?? null);
    this.applyData(source);
  }

  // Chargement centralisé depuis le service (réel + mock)
  private loadAllFromService() {
    const entiteId = Number(this.selectedEntiteId);
    if (this.selectedEntiteId === null || this.selectedEntiteId === undefined || Number.isNaN(entiteId) || (!this.isSuperAdmin && entiteId <= 0)) {
      console.warn('Outil-suivi: entiteId non disponible, requête API annulée.');
      return;
    }

    // Load Synthese as well when entity changes
    this.fetchSynthese();

    this.outilSuiviSrv.loadAll(entiteId).subscribe({
      next: (data: OutilSuiviResponse) => {
        this.lastPayload = data;
        this.warnings = data.warnings ?? [];
        this.issuesByYear = data.issuesByYear ?? {};
        const source = this.useMockData
          ? (data.mock ?? data.real ?? null)
          : (data.real ?? data.mock ?? null);
        this.applyData(source);
      },
      error: _ => {
        this.lastPayload = null;
        this.warnings = ['Erreur lors du chargement des données.'];
        this.issuesByYear = {};
        this.applyData(null);
      }
    });
  }

  // =============================================================
  // Actions de carte: menu download (PDF/CSV)
  // =============================================================
  cardMenuOpen: { [key: string]: boolean } = { g1: false, g2: false, g3: false, g4: false, g5: false };
  toggleMenu(key: 'g1' | 'g2' | 'g3' | 'g4' | 'g5') {
    this.cardMenuOpen[key] = !this.cardMenuOpen[key];
    // Fermer les menus de sélection (années et postes) quand on ouvre le menu télécharger
    if (this.cardMenuOpen[key]) {
      if (this.compareMenuOpen) this.closeCompareMenu();
      if (this.comp4PostesMenuOpen) this.closeComp4PostesMenu();
    }
  }
  closeMenus() { this.cardMenuOpen = { g1: false, g2: false, g3: false, g4: false, g5: false }; }


  private downloadBlob(content: Blob, filename: string) {
    const url = URL.createObjectURL(content);
    const a = document.createElement('a');
    a.href = url; a.download = filename; a.click();
    URL.revokeObjectURL(url);
  }
  private loadJsPdf(): Promise<any> {
    return new Promise((resolve, reject) => {
      const w = window as any;
      if (w.jspdf?.jsPDF) return resolve(w.jspdf.jsPDF);
      const script = document.createElement('script');
      script.src = 'https://cdn.jsdelivr.net/npm/jspdf@2.5.1/dist/jspdf.umd.min.js';
      script.async = true;
      script.onload = () => resolve((window as any).jspdf.jsPDF);
      script.onerror = reject;
      document.body.appendChild(script);
    });
  }
  private loadHtml2Canvas(): Promise<any> {
    return new Promise((resolve, reject) => {
      const w = window as any;
      if (w.html2canvas) return resolve(w.html2canvas);
      const script = document.createElement('script');
      script.src = 'https://cdn.jsdelivr.net/npm/html2canvas@1.4.1/dist/html2canvas.min.js';
      script.async = true;
      script.onload = () => resolve((window as any).html2canvas);
      script.onerror = reject;
      document.body.appendChild(script);
    });
  }
  private async elementToPngDataUrl(el: Element): Promise<string> {
    const html2canvas = await this.loadHtml2Canvas();
    const node = (el as HTMLElement).closest('.card') || (el as HTMLElement);
    const canvas: HTMLCanvasElement = await html2canvas(node, {
      backgroundColor: '#ffffff',
      scale: 2,
      useCORS: true,
      allowTaint: true,
      logging: false,
      windowWidth: document.documentElement.scrollWidth,
      ignoreElements: (element: Element) => {
        const cls = (element as HTMLElement).classList;
        return !!(cls && (cls.contains('card-actions') || cls.contains('icon-btn') || cls.contains('dropdown')));
      }
    });
    return canvas.toDataURL('image/png');
  }
  async downloadPdfFor(key: 'g1' | 'g2' | 'g3' | 'g4' | 'g5', svgRef: Element | null) {
    if (!svgRef) {
      // Fallback: chercher un élément portant l’attribut data-chart correspondant
      svgRef = document.querySelector(`[data-chart="${key}"]`);
      if (!svgRef) return;
    }
    try {
      const dataUrl = await this.elementToPngDataUrl(svgRef);
      const jsPDFCtor = await this.loadJsPdf();
      const doc = new jsPDFCtor({ orientation: 'landscape', unit: 'pt', format: 'a4' });
      const pageW = doc.internal.pageSize.getWidth();
      const pageH = doc.internal.pageSize.getHeight();
      const margin = 24;
      const maxW = pageW - margin * 2;
      const maxH = pageH - margin * 2;
      const img = new Image();
      const dims: { w: number; h: number } = await new Promise((res) => {
        img.onload = () => res({ w: img.width, h: img.height });
        img.src = dataUrl;
      });
      const ratio = Math.min(maxW / dims.w, maxH / dims.h);
      const drawW = Math.max(1, Math.floor(dims.w * ratio));
      const drawH = Math.max(1, Math.floor(dims.h * ratio));
      const x = (pageW - drawW) / 2;
      const y = (pageH - drawH) / 2;
      doc.addImage(dataUrl, 'PNG', x, y, drawW, drawH);
      doc.save(`export_${key}.pdf`);
    } catch (e) {
      console.error('Export PDF échoué', e);
    } finally {
      this.closeMenus();
    }
  }
  downloadCsvFor(key: 'g1' | 'g2' | 'g3' | 'g4' | 'g5') {
    let csv = '';
    if (key === 'g1') {
      csv += 'Annee;Objectif;Realise;Diff%\n';
      this.years.forEach((y, i) => {
        const o = this.getYearObj(i);
        const r = this.getYearRea(i);
        const d = this.getYearDiffText(i);
        csv += `${y};${o ?? ''};${r ?? ''};${d}\n`;
      });
    } else if (key === 'g2') {
      csv += 'Annee;Total_tCO2;Diff_vs_ref%\n';
      this.years.forEach((y, i) => {
        const t = this.globalTotals[i] ?? '';
        const d = this.getGlobalDiffPct(i);
        csv += `${y};${t};${d}\n`;
      });
    } else if (key === 'g3') {
      const yearSel = this.selectedYearForPostes ?? this.years[0];
      csv += `Poste;Objectif_${yearSel ?? ''};Realise_${yearSel ?? ''};Diff%\n`;
      const o = yearSel ? (this.postesObjectifParAn[yearSel] ?? []) : [];
      const r = yearSel ? (this.postesRealiseParAn[yearSel] ?? []) : [];
      this.postes.forEach((p, i) => {
        const oi = o[i] ?? '';
        const ri = r[i] ?? '';
        const d = this.getPostDiffPct(typeof oi === 'number' ? oi : NaN, typeof ri === 'number' ? ri : NaN);
        csv += `${p};${oi};${ri};${d}\n`;
      });
    } else if (key === 'g4') {
      csv += `Poste;${this.compareYears.map(y => `Realise_${y}`).join(';')};Diff_vs_premiere%\n`;
      this.postes.forEach((p, i) => {
        const vals = this.compareYears.map(y => (this.postesRealiseParAn[y]?.[i] ?? ''));
        const d = this.compareYears.length > 1 ? this.comp4DiffPct(this.compareYears[this.compareYears.length - 1], i) : '-';
        csv += `${p};${vals.join(';')};${d}\n`;
      });
    }
    this.downloadBlob(new Blob([csv], { type: 'text/csv;charset=utf-8;' }), `export_${key}.csv`);
    this.closeMenus();
  }

  exportSyntheseExcel(): void {
    const entiteToUse = this.selectedEntiteId;
    if (entiteToUse === undefined || entiteToUse === null || !this.selectedSyntheseYear) return;

    const obs = this.syntheseService.exportExcel(entiteToUse, this.selectedSyntheseYear);
    if (!obs) return;

    this.exportingExcel = true;
    this.syntheseExportError = null;

    obs.subscribe({
      next: resp => {
        this.exportingExcel = false;
        const blob = resp.body;
        if (!blob) {
          this.syntheseExportError = 'Fichier Excel vide reçu du serveur.';
          return;
        }
        const disposition = resp.headers.get('Content-Disposition') || '';
        const match = disposition.match(/filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?/i);
        const slug = this.slugifyFilename(this.entiteName || `entite-${entiteToUse}`);
        const fallbackName = `bilan-carbone_${slug}_${this.syntheseYearRangeLabel}.xlsx`;
        const filename = match?.[1] ? decodeURIComponent(match[1]) : fallbackName;
        this.downloadBlob(blob, filename);
      },
      error: err => {
        this.exportingExcel = false;
        console.error('Erreur export Excel synthèse', err);
        this.syntheseExportError = 'Impossible de générer l’export Excel pour cet établissement.';
      }
    });
  }

  async exportSyntheseBegesPdf(): Promise<void> {
    if (!this.selectedSyntheseYear || !this.lastSyntheseResult || this.avertissementsCalcul.length) {
      this.syntheseExportError = 'Le PDF BEGES définitif nécessite une synthèse calculable sans avertissement.';
      return;
    }
    this.exportingBegesPdf = true;
    this.syntheseExportError = null;

    try {
      const [{ jsPDF }, { default: autoTable }] = await Promise.all([
        import('jspdf'),
        import('jspdf-autotable')
      ]);

      const doc = new jsPDF({ orientation: 'portrait', unit: 'pt', format: 'a4' });
      const entiteLabel = this.entiteName || `Entité #${this.selectedEntiteId}`;
      const dateStr = new Date().toLocaleDateString('fr-FR');
      const fmt = (v: number | undefined | null, digits = 2) =>
        v !== undefined && v !== null && Number.isFinite(v)
          ? v.toLocaleString('fr-FR', { minimumFractionDigits: digits, maximumFractionDigits: digits })
          : '-';

      // En-tête document
      doc.setFontSize(15);
      doc.setTextColor(31, 78, 120);
      doc.text(this.bilanMixte?'Bilan réconcilié — rapport indicatif (non BEGES)':'Bilan des Émissions de Gaz à Effet de Serre (BEGES)', 40, 44);

      doc.setFontSize(10);
      doc.setTextColor(60, 60, 60);
      doc.text(`Établissement : ${entiteLabel}`, 40, 64);
      doc.text(`Année universitaire : ${this.syntheseYearRangeLabel}`, 40, 79);
      doc.text(`Date d'export : ${dateStr}`, 40, 94);

      // Tableau 1 : Synthèse par poste
      const totalGlobal = this.total || 0;
      const posteRows = this.sectors.map(s => [
        s.label,
        fmt(s.value),
        totalGlobal > 0 ? `${fmt((s.value / totalGlobal) * 100, 1)} %` : '0,0 %'
      ]);
      posteRows.push([this.libelleTotal(this.sourceBilan,this.avertissementsCalcul), fmt(totalGlobal), totalGlobal > 0 ? '100,0 %' : '0,0 %']);

      autoTable(doc, {
        startY: 112,
        head: [['Poste d\'émission', 'Émissions (tCO2e)', 'Part (%)']],
        body: posteRows,
        theme: 'grid',
        headStyles: { fillColor: [31, 78, 120], textColor: 255, fontSize: 9 },
        bodyStyles: { fontSize: 8.5 },
        columnStyles: { 1: { halign: 'right' }, 2: { halign: 'right' } },
        didParseCell: data => {
          if (data.section === 'body' && data.row.index === posteRows.length - 1) {
            data.cell.styles.fontStyle = 'bold';
            data.cell.styles.fillColor = [235, 241, 248];
          }
        }
      });

      // Tableau 2 : Bilan réglementaire BEGES par Scope / Poste
      const scopeRows = this.bilanMixte && !this.scopeReference
        ? [["Ventilation historique indisponible", "—"]] : this.scopes.map(sc => [sc.label, fmt(sc.value)]);
      scopeRows.push([this.consolideMixte?'Total scopes consolidés (indicatif)':this.scopesSecteurs?'Total scopes ajustés aux secteurs recalculés (indicatif)':this.bilanMixte?(this.scopesAjustes?'Total scopes historiques ajustés (indicatif)':'Total scopes historiques (référence)'):'Bilan carbone total (Scopes)', fmt(this.scopesTotal)]);
      if(this.ecartScopesReference!=null) scopeRows.push(['Écart résiduel secteurs / ventilation affichée',fmt(this.ecartScopesReference)]);
      const evitee=(this.bilanMixte ? this.referenceHistorique : this.lastSyntheseResult)?.emissionEvitee;
      if (evitee != null) {
        scopeRows.push([this.scopesAjustes?'Émissions évitées historiques (non ajustées)':'Émissions évitées (hors bilan)', fmt(evitee)]);
      }

      const afterPostesY = (doc as any).lastAutoTable?.finalY ? (doc as any).lastAutoTable.finalY + 20 : 340;
      autoTable(doc, {
        startY: afterPostesY,
        head: [[this.consolideMixte?'Scopes consolidés — indicatifs, source active de chaque établissement':this.scopesSecteurs?'Scopes ajustés aux secteurs recalculés — indicatifs':this.bilanMixte?(this.scopesAjustes?'Scopes historiques ajustés — indicatifs':'Scopes historiques de référence — distincts du bilan mixte'):'Poste réglementaire BEGES', 'Émissions (tCO2e)']],
        body: scopeRows,
        theme: 'grid',
        headStyles: { fillColor: [31, 78, 120], textColor: 255, fontSize: 9 },
        bodyStyles: { fontSize: 8 },
        columnStyles: { 1: { halign: 'right' } },
        didParseCell: data => {
          const label = String(data.row.raw && Array.isArray(data.row.raw) ? data.row.raw[0] : '');
          if (data.section === 'body' && label.startsWith('Bilan carbone total')) {
            data.cell.styles.fontStyle = 'bold';
            data.cell.styles.fillColor = [235, 241, 248];
          }
        }
      });

      // Tableau 3 : Indicateurs de surface et d'intensité
      const indRows = [
        ['Effectif total (étudiants + salariés)', this.effectifTotal !== undefined ? String(this.effectifTotal) : '-', 'usagers'],
        ['Surface totale des campus / bâtiments', fmt(this.surfaceTotaleBatiments), 'm²'],
        ['Bilan carbone par usager', fmt(this.bilanCarboneTotalParUsager), 'kgCO2e/usager'],
        ['Bilan carbone par m²', fmt(this.bilanCarboneTotalParM2), 'kgCO2e/m²'],
        ['Consommation d\'énergie finale par m²', fmt(this.consoEnergieFinaleParM2), 'kWh/m²'],
        ['Intensité carbone de l\'énergie par m²', fmt(this.intensiteCarboneParM2), 'kgCO2e/m²']
      ];

      const afterScopesY = (doc as any).lastAutoTable?.finalY ? (doc as any).lastAutoTable.finalY + 20 : 600;
      autoTable(doc, {
        startY: afterScopesY,
        head: [['Indicateur', 'Valeur', 'Unité']],
        body: indRows,
        theme: 'grid',
        headStyles: { fillColor: [31, 78, 120], textColor: 255, fontSize: 9 },
        bodyStyles: { fontSize: 8.5 },
        columnStyles: { 1: { halign: 'right' } }
      });

      if (this.lastSyntheseResult?.noteReconciliationScopes) {
        autoTable(doc, {
          startY: ((doc as any).lastAutoTable?.finalY ?? 650) + 20,
          head: [[this.bilanMixte?'Réconciliation par secteur — limites méthodologiques':'Réconciliation des scopes historiques']],
          body: [[this.lastSyntheseResult.noteReconciliationScopes],...(this.dateValidation?[['Validation : '+this.dateValidation]]:[]),...this.limitesBilan.map(l=>[l]),...(this.referenceHistorique?.avertissementsCalcul??[]).map(l=>['Référence historique : '+l])],
          theme: 'grid'
        });
      }
      const pageCount = doc.getNumberOfPages();
      for (let i = 1; i <= pageCount; i++) {
        doc.setPage(i);
        doc.setFontSize(8);
        doc.setTextColor(130, 130, 130);
        doc.text(
          `TCUCL — ${entiteLabel} (${this.syntheseYearRangeLabel}) — Page ${i}/${pageCount}`,
          40,
          doc.internal.pageSize.getHeight() - 20
        );
      }

      const slug = this.slugifyFilename(entiteLabel);
      doc.save(`${this.bilanMixte?"bilan-reconcilie":"bilan-beges"}_${slug}_${this.syntheseYearRangeLabel}.pdf`);
    } catch (e) {
      console.error('Erreur export PDF BEGES', e);
      this.syntheseExportError = 'Impossible de générer le PDF BEGES.';
    } finally {
      this.exportingBegesPdf = false;
    }
  }

  private slugifyFilename(input: string): string {
    return input
      .normalize('NFD')
      .replace(/[\u0300-\u036f]/g, '')
      .toLowerCase()
      .replace(/[^a-z0-9]+/g, '-')
      .replace(/^-+|-+$/g, '') || 'etablissement';
  }
}
