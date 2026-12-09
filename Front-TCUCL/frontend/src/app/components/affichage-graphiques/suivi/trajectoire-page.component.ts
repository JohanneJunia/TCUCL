import {Component, OnInit} from '@angular/core';
import {Router} from '@angular/router';
import {AuthService} from '../../../services/auth.service';
import { AvertissementsCalculComponent } from '../../avertissements-calcul.component';
import {SyntheseEgesService, avertissementsSynthese} from '../../../services/synthese-eges.service';
import {CommonModule, NgClass} from '@angular/common';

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
  currentYear: number = new Date().getFullYear();
  source2019Label: string = 'Valeurs indicatives par défaut (aucune donnée 2019 enregistrée en base pour cette entité)';
  source2019Details: string = 'Les chiffres affichés dans la colonne 2019 sont des valeurs de référence par défaut (les valeurs à 0 ou "-" correspondent aux indicateurs non renseignés).';

  constructor(
    private router: Router,
    private auth: AuthService,
    private syntheseService: SyntheseEgesService
  ) {}

  navigateToDashboard() {
    this.router.navigate(['/dashboard']);
  }

  goToRecap() {
    this.router.navigate(['/synthese-eges']);
  }

  ngOnInit(): void {
    this.loadIndicators();
    this.fetchRealIndicators();
  }

  private parseNumeric2019(val: string | number | undefined): number {
    if (typeof val === 'number') return val;
    if (!val || val === '-') return 0;
    const cleaned = String(val).replace(/\s+/g, '').replace(',', '.');
    const parsed = Number(cleaned);
    return isNaN(parsed) ? 0 : parsed;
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

        if (synth2019.surfaceTotaleBatiments != null && Number(synth2019.surfaceTotaleBatiments) > 0) {
          const row = this.indicators.find(i => i.label === 'Surface totale déclarée (m²)');
          if (row) {
            row.value2019 = Math.round(Number(synth2019.surfaceTotaleBatiments));
            hasBddData = true;
          }
        }
        if (synth2019.consoEnergieFinale != null && Number(synth2019.consoEnergieFinale) > 0) {
          const row = this.indicators.find(i => i.label === 'Consommation d’énergie');
          if (row) {
            row.value2019 = Math.round(Number(synth2019.consoEnergieFinale));
            hasBddData = true;
          }
        }
        if (synth2019.intensiteCarboneParM2 != null && Number(synth2019.intensiteCarboneParM2) > 0) {
          const row = this.indicators.find(i => i.label === 'Intensité carbone de l’énergie');
          if (row) {
            row.value2019 = Number(Number(synth2019.intensiteCarboneParM2).toFixed(2));
            hasBddData = true;
          }
        }

        if (hasBddData) {
          this.source2019Label = 'Données historiques enregistrées en base pour l’entité (exercice 2019)';
          this.source2019Details = 'Les valeurs 2019 proviennent de la synthèse EGES 2019 enregistrée pour votre entité (complétées par les valeurs par défaut pour les indicateurs non saisis).';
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
        if (synth.consoEnergieFinale != null) {
          const val = Math.round(Number(synth.consoEnergieFinale));
          const row = this.indicators.find(i => i.label === 'Consommation d’énergie');
          if (row) {
            row.valueCurrent = val;
            row.evolution = this.getEvolution(this.parseNumeric2019(row.value2019), val);
          }
        }
        if (synth.intensiteCarboneParM2 != null) {
          const val = Number(Number(synth.intensiteCarboneParM2).toFixed(2));
          const row = this.indicators.find(i => i.label === 'Intensité carbone de l’énergie');
          if (row) {
            row.valueCurrent = val;
            row.evolution = this.getEvolution(this.parseNumeric2019(row.value2019), val);
          }
        }
        if (synth.surfaceTotaleBatiments != null) {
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
      { label: 'Surface totale déclarée (m²)', value2019: '-', valueCurrent: 0, evolution: '-' },
      { label: 'Consommation d’énergie', value2019: 3600, valueCurrent: 0, evolution: this.getEvolution(3600, 0) },
      { label: '  dont chauffage', value2019: 1500, valueCurrent: 0, evolution: this.getEvolution(1500, 0) },
      { label: '  dont électricité', value2019: 2100, valueCurrent: 0, evolution: this.getEvolution(2100, 0) },
      { label: 'Intensité carbone de l’énergie', value2019: 177.02, valueCurrent: 0, evolution: this.getEvolution(177.02, 0) },

      { label: 'DÉPLACEMENTS DOMICILE TRAVAIL', section: true },
      { label: 'Distance totale réalisée salarié', value2019: '2 694 930', valueCurrent: 0, evolution: this.getEvolution(2694930, 0) },
      { label: 'Part modale voiture', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },
      { label: 'Part modale voiture électrique', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },
      { label: 'Part modale modes doux', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },
      { label: 'Distance totale réalisée étudiants', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },
      { label: '  Part modale voiture', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },
      { label: '  Part modale voiture électrique', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },
      { label: '  Part modale modes doux', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },
      { label: 'Intensité carbone des trajets', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },

      { label: 'DÉPLACEMENTS INTERNATIONAUX', section: true },
      { label: 'Distance totale', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },
      { label: 'Intensité carbone des trajets', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },

      { label: 'IMMOBILISATIONS', section: true },
      { label: 'Nombre mobilier', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },
      { label: 'Nombre d’équipements numériques', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },

      { label: 'DÉCHETS', section: true },
      { label: 'Quantité de déchets', value2019: 0, valueCurrent: 0, evolution: this.getEvolution(0, 0) },
    ];
  }

  getEvolution(value2019: number, valueCurrent: number): string {
    if (!value2019 || value2019 === 0) return '-';
    const evolution = ((valueCurrent - value2019) / value2019) * 100;
    const formatted = evolution.toFixed(0);
    return `${formatted}%`;
  }

  isGreen(evolution: string): boolean {
    return evolution.startsWith('-');
  }
}
