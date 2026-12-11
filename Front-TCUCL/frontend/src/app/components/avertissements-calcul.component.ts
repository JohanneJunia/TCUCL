import { Component, Input } from '@angular/core';
import { CommonModule } from '@angular/common';
import { libelleSourceBilan, SyntheseEgesResult } from '../services/synthese-eges.service';

@Component({
  selector: 'app-avertissements-calcul',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div *ngIf="source && !messages.length" class="source-bilan" role="status">
      <strong>{{ libelleSource(source) }}</strong>
      <span *ngIf="dateValidation"> · Validé le {{ dateValidation | date:'dd/MM/yyyy HH:mm' }}</span>
    </div>
    <details *ngIf="limites.length || note" class="limites-bilan">
      <summary>Informations et limites méthodologiques</summary>
      <p *ngIf="note">{{note}}</p>
      <ul><li *ngFor="let limite of limites">{{limite}}</li></ul>
    </details>
    <div *ngIf="messages.length" class="alerte-calcul" role="status">
      <strong>Bilan incomplet — résultats provisoires</strong>
      <p>Les chiffres affichés excluent les contributions non calculables.
        Un zéro ne signifie pas nécessairement une absence d'émissions.</p>
      <details>
        <summary>{{ messages.length }} avertissement(s) de calcul</summary>
        <ul><li *ngFor="let message of messages">{{ message }}</li></ul>
      </details>
    </div>
  `,
  styles: [`
    .alerte-calcul { background: #f8f5ef; color: #3d3528; border: 1px solid #d8c9b0;
      border-radius: 8px; padding: 12px 16px; margin: 12px 0; font: inherit; }
    .source-bilan { border: 1px solid #d5e1e6; background: #f4f8fa; color: #263b49;
      border-radius: 8px; padding: 9px 12px; margin: 10px 0; font: inherit; }
    .limites-bilan { padding: 8px 12px; border: 1px solid #e2e2e2; border-radius: 8px; margin: 8px 0; }
    p { margin: 6px 0; } summary { cursor: pointer; font-weight: 600; }
    ul { max-height: 16rem; overflow-y: auto; padding-left: 1.4rem; margin-bottom: 0; }
    li { overflow-wrap: anywhere; }
  `]
})
export class AvertissementsCalculComponent {
  @Input() messages: string[] = [];
  @Input() source?: SyntheseEgesResult['sourceBilan'];
  @Input() dateValidation?: string | null;
  @Input() limites: string[] = [];
  @Input() note?: string | null;
  libelleSource = libelleSourceBilan;
}
