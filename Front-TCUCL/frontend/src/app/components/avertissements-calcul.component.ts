import { Component, Input } from '@angular/core';
import { CommonModule } from '@angular/common';

@Component({
  selector: 'app-avertissements-calcul',
  standalone: true,
  imports: [CommonModule],
  template: `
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
    p { margin: 6px 0; } summary { cursor: pointer; font-weight: 600; }
    ul { max-height: 16rem; overflow-y: auto; padding-left: 1.4rem; margin-bottom: 0; }
    li { overflow-wrap: anywhere; }
  `]
})
export class AvertissementsCalculComponent {
  @Input() messages: string[] = [];
}
