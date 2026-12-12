import { Injectable, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';

export interface Notification {
  id: number;
  type: 'erreur' | 'info';
  texte: string;
}

/** Messages courts affichés en bas d'écran, pour que l'utilisateur sache qu'une action a échoué. */
@Injectable({ providedIn: 'root' })
export class NotificationService {
  static readonly DUREE_MS = 8000;
  readonly messages = signal<Notification[]>([]);
  private prochainId = 1;

  erreur(texte: string): void {
    this.ajouter('erreur', texte);
  }

  info(texte: string): void {
    this.ajouter('info', texte);
  }

  /**
   * Signale l'échec d'un appel HTTP. Une 401 n'est pas signalée ici : l'intercepteur de session
   * renvoie déjà vers la page de connexion avec son propre message.
   */
  erreurHttp(err: unknown, action: string): void {
    if (err instanceof HttpErrorResponse && err.status === 401) return;
    this.erreur(`${action} : ${NotificationService.raison(err)}`);
  }

  fermer(id: number): void {
    this.messages.update(liste => liste.filter(m => m.id !== id));
  }

  static raison(err: unknown): string {
    if (!(err instanceof HttpErrorResponse)) return 'erreur inattendue.';
    if (err.status === 0) return 'serveur injoignable. Vérifiez votre connexion puis réessayez.';
    if (err.status === 403) return 'vous n\'avez pas les droits nécessaires.';
    const detail = NotificationService.detail(err.error);
    if (err.status >= 400 && err.status < 500 && detail) return detail;
    return err.status >= 500
      ? `erreur du serveur (${err.status}). Vos dernières modifications n'ont peut-être pas été enregistrées.`
      : `requête refusée (${err.status}).`;
  }

  private static detail(corps: unknown): string | null {
    if (typeof corps === 'string') {
      const texte = corps.trim();
      return texte && !texte.startsWith('<') && texte.length <= 300 ? texte : null;
    }
    if (corps && typeof corps === 'object' && typeof (corps as { message?: unknown }).message === 'string') {
      return (corps as { message: string }).message;
    }
    return null;
  }

  private ajouter(type: Notification['type'], texte: string): void {
    // Le même message répété (plusieurs champs en échec) ne s'affiche qu'une fois.
    if (this.messages().some(m => m.texte === texte)) return;
    const id = this.prochainId++;
    this.messages.update(liste => [...liste.slice(-3), { id, type, texte }]);
    setTimeout(() => this.fermer(id), NotificationService.DUREE_MS);
  }
}
