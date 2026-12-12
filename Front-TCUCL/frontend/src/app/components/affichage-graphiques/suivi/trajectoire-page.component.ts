import {Component, OnInit} from '@angular/core';
import {Router} from '@angular/router';
import {AuthService} from '../../../services/auth.service';
import { AvertissementsCalculComponent } from '../../avertissements-calcul.component';
import {SyntheseEgesService, avertissementsSynthese} from '../../../services/synthese-eges.service';
import {CommonModule, NgClass} from '@angular/common';
import {AnneeService} from '../../../services/annee.service';

interface Indicator {
  label: string;
  value2019?: string | number;
  valueCurrent?: string | number;
  evolution?: string;
  section?: boolean;
}

@Component({
  selector: 'app-indicators',
  standalone: true,
  imports: [CommonModule, NgClass, AvertissementsCalculComponent],
  templateUrl: './trajectoire-page.component.html',
  styleUrls: ['./trajectoire-page.component.scss']
})
export class TrajectoireComponent implements OnInit {
  indicators: Indicator[] = [];
  avertissementsCalcul: string[] = [];
  currentYear: number;
  source2019Label: string = 'Données 2019 non disponibles ou en cours de chargement';
  source2019Details: string = 'Les indicateurs non retournés par la synthèse sont affichés avec « - », sans valeur fictive.';

  constructor(
    private router: Router,
    private auth: AuthService,
    private syntheseService: SyntheseEgesService,
    anneeService: AnneeService
  ) { this.currentYear = anneeService.getCurrentAcademicYear(); }

  navigateToDashboard() {
    this.router.navigate(['/dashboard']);
  }

  goToRecap() {
    this.router.navigate(['/outil-de-suivi'], { queryParams: { onglet: 'synthese' } });
  }

  ngOnInit(): void {
    this.loadIndicators();
    this.fetchRealIndicators();
  }

  private parseNumeric2019(val: string | number | undefined): number {
    if (typeof val === 'number') return val;
    if (!val || val === '-') return NaN;
    const cleaned = String(val).replace(/\s+/g, '').replace(',', '.');
    const parsed = Number(cleaned);
    return Number.isFinite(parsed) ? parsed : NaN;
  }

  fetchRealIndicators(): void {
    const user = this.auth.getUserInfo()();
    const entiteId = user?.entiteId ?? user?.entiteID;
    if (!entiteId) return;

    this.syntheseService.getSynthese(entiteId, 2019)?.subscribe({
      next: (synth2019) => {
        if (!synth2019) return;
        this.avertissementsCalcul.push(...avertissementsSynthese(synth2019).map(m => "2019 : " + m));
        let hasBddData = false;

        if (synth2019.surfaceTotaleBatiments != null && Number.isFinite(synth2019.surfaceTotaleBatiments)) {
          const row = this.indicators.find(i => i.label === 'Surface totale déclarée (m²)');
          if (row) {
            row.value2019 = Math.round(Number(synth2019.surfaceTotaleBatiments));
            hasBddData = true;
          }
        }
        if (synth2019.consoEnergieFinale != null && Number.isFinite(synth2019.consoEnergieFinale)) {
          const row = this.indicators.find(i => i.label === 'Consommation d’énergie');
          if (row) {
            row.value2019 = Math.round(Number(synth2019.consoEnergieFinale));
            hasBddData = true;
          }
        }
        if (synth2019.intensiteCarboneParM2 != null && Number.isFinite(synth2019.intensiteCarboneParM2)) {
          const row = this.indicators.find(i => i.label === 'Intensité carbone de l’énergie');
          if (row) {
            row.value2019 = Number(Number(synth2019.intensiteCarboneParM2).toFixed(2));
            hasBddData = true;
          }
        }

        if (hasBddData) {
          this.source2019Label = 'Données historiques enregistrées en base pour l’entité (exercice 2019)';
          this.source2019Details = 'Les valeurs disponibles proviennent de la synthèse EGES 2019 de votre entité ; les autres restent non renseignées.';
        }
        this.loadCurrentYearIndicators(entiteId);
      },
      error: () => this.loadCurrentYearIndicators(entiteId)
    });
  }

  private loadCurrentYearIndicators(entiteId: number): void {
    this.syntheseService.getSynthese(entiteId, this.currentYear)?.subscribe({
      next: (synth) => {
        if (!synth) return;
        this.avertissementsCalcul.push(...avertissementsSynthese(synth).map(m => this.currentYear + " : " + m));
        if (synth.consoEnergieFinale != null && Number.isFinite(synth.consoEnergieFinale)) {
          const val = Math.round(Number(synth.consoEnergieFinale));
          const row = this.indicators.find(i => i.label === 'Consommation d’énergie');
          if (row) {
            row.valueCurrent = val;
            row.evolution = this.getEvolution(this.parseNumeric2019(row.value2019), val);
          }
        }
        if (synth.intensiteCarboneParM2 != null && Number.isFinite(synth.intensiteCarboneParM2)) {
          const val = Number(Number(synth.intensiteCarboneParM2).toFixed(2));
          const row = this.indicators.find(i => i.label === 'Intensité carbone de l’énergie');
          if (row) {
            row.valueCurrent = val;
            row.evolution = this.getEvolution(this.parseNumeric2019(row.value2019), val);
          }
        }
        if (synth.surfaceTotaleBatiments != null && Number.isFinite(synth.surfaceTotaleBatiments)) {
          const row = this.indicators.find(i => i.label === 'Surface totale déclarée (m²)');
          if (row) {
            row.valueCurrent = Math.round(Number(synth.surfaceTotaleBatiments));
            row.evolution = this.getEvolution(this.parseNumeric2019(row.value2019), Number(row.valueCurrent));
          }
        }
      },
      error: err => console.error('Erreur chargement synthèse pour indicateurs', err)
    });
  }

  loadIndicators(): void {
    this.indicators = [
      { label: 'ÉNERGIE ET BÂTIMENTS', section: true },
      { label: 'Surface totale déclarée (m²)', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: 'Consommation d’énergie', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: '  dont chauffage', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: '  dont électricité', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: 'Intensité carbone de l’énergie', value2019: '-', valueCurrent: '-', evolution: '-' },

      { label: 'DÉPLACEMENTS DOMICILE TRAVAIL', section: true },
      { label: 'Distance totale réalisée salarié', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: 'Part modale voiture', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: 'Part modale voiture électrique', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: 'Part modale modes doux', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: 'Distance totale réalisée étudiants', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: '  Part modale voiture', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: '  Part modale voiture électrique', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: '  Part modale modes doux', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: 'Intensité carbone des trajets', value2019: '-', valueCurrent: '-', evolution: '-' },

      { label: 'DÉPLACEMENTS INTERNATIONAUX', section: true },
      { label: 'Distance totale', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: 'Intensité carbone des trajets', value2019: '-', valueCurrent: '-', evolution: '-' },

      { label: 'IMMOBILISATIONS', section: true },
      { label: 'Nombre mobilier', value2019: '-', valueCurrent: '-', evolution: '-' },
      { label: 'Nombre d’équipements numériques', value2019: '-', valueCurrent: '-', evolution: '-' },

      { label: 'DÉCHETS', section: true },
      { label: 'Quantité de déchets', value2019: '-', valueCurrent: '-', evolution: '-' },
    ];
  }

  getEvolution(value2019: number, valueCurrent: number): string {
    if (!Number.isFinite(value2019) || !Number.isFinite(valueCurrent) || value2019 === 0) return '-';
    const evolution = ((valueCurrent - value2019) / value2019) * 100;
    const formatted = evolution.toFixed(0);
    return `${formatted}%`;
  }

  isGreen(evolution: string): boolean {
    return evolution !== '-' && evolution.startsWith('-');
  }
}
