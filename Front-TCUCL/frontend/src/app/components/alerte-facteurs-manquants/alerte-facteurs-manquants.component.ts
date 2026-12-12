import { Component, inject } from '@angular/core';
import { FacteursManquantsService } from '../../services/facteurs-manquants.service';

@Component({
  selector: 'app-alerte-facteurs-manquants',
  standalone: true,
  template: `
    @if (releve.nombre() > 0) {
      <div class="alerte" role="alert">
        <strong>
          {{ releve.nombre() }} facteur{{ releve.nombre() > 1 ? 's' : '' }} d'émission
          introuvable{{ releve.nombre() > 1 ? 's' : '' }} pour cette année.
        </strong>
        Les postes concernés sont comptés pour 0 : le résultat de cet onglet est sous-estimé.
        Importez le référentiel de facteurs de l'année dans les paramètres.
        @if (releve.detail().length > 0) {
          <details>
            <summary>Voir les facteurs concernés</summary>
            <ul>
              @for (facteur of releve.detail(); track facteur) {
                <li>{{ facteur }}</li>
              }
            </ul>
            @if (releve.nombre() > releve.detail().length) {
              <p>… et {{ releve.nombre() - releve.detail().length }} autre(s).</p>
            }
          </details>
        }
      </div>
    }
  `,
  styles: [`
    .alerte {
      margin: 12px 24px;
      padding: 12px 16px;
      border-left: 4px solid #b9770e;
      background: #fdf3e1;
      color: #4a3205;
      border-radius: 4px;
      font-size: 0.95rem;
      line-height: 1.4;
    }
    details { margin-top: 6px; }
    summary { cursor: pointer; }
    ul { margin: 6px 0 0; padding-left: 20px; }
  `],
})
export class AlerteFacteursManquantsComponent {
  readonly releve = inject(FacteursManquantsService);
}
