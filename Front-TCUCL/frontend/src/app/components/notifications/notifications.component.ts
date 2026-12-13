import { Component, inject } from '@angular/core';
import { NotificationService } from '../../services/notification.service';

@Component({
  selector: 'app-notifications',
  standalone: true,
  template: `
    <div class="pile" aria-live="assertive">
      @for (m of service.messages(); track m.id) {
        <div class="message" [class.erreur]="m.type === 'erreur'" role="alert">
          <span>{{ m.texte }}</span>
          <button type="button" (click)="service.fermer(m.id)" aria-label="Fermer le message">×</button>
        </div>
      }
    </div>
  `,
  styles: [`
    .pile {
      position: fixed; right: 16px; bottom: 16px; z-index: 1000;
      display: flex; flex-direction: column; gap: 8px; max-width: min(420px, calc(100vw - 32px));
    }
    .message {
      display: flex; align-items: flex-start; gap: 12px;
      padding: 12px 14px; border-radius: 6px; background: #1f3a5f; color: #fff;
      box-shadow: 0 4px 14px rgba(0, 0, 0, 0.18); font-size: 0.95rem; line-height: 1.4;
    }
    .message.erreur { background: #8a1c1c; }
    span { flex: 1; }
    button {
      background: none; border: none; color: inherit; font-size: 1.2rem; line-height: 1;
      cursor: pointer; padding: 0 2px;
    }
  `],
})
export class NotificationsComponent {
  readonly service = inject(NotificationService);
}
