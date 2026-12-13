import { Injectable, computed, inject, signal } from '@angular/core';
import { NavigationStart, Router } from '@angular/router';
import { filter } from 'rxjs';

/** En-têtes posés par le back quand un calcul a utilisé un facteur d'émission absent (compté pour 0). */
export const ENTETE_FACTEURS_MANQUANTS = 'X-Facteurs-Manquants';
export const ENTETE_FACTEURS_MANQUANTS_DETAIL = 'X-Facteurs-Manquants-Detail';

/** Dernier relevé des facteurs absents pour le résultat d'onglet affiché. */
@Injectable({ providedIn: 'root' })
export class FacteursManquantsService {
  private readonly etat = signal<{ nombre: number; detail: string[] }>({ nombre: 0, detail: [] });
  private versionRequete = 0;
  private derniereUrl?: string;
  readonly nombre = computed(() => this.etat().nombre);
  readonly detail = computed(() => this.etat().detail);

  constructor() {
    // Un relevé ne vaut que pour la page qui l'a produit.
    inject(Router).events.pipe(filter(e => e instanceof NavigationStart)).subscribe(() => {
      this.versionRequete++;
      this.derniereUrl = undefined;
      this.effacer();
    });
  }

  commencerRequete(url: string): number {
    if (url !== this.derniereUrl) this.effacer();
    this.derniereUrl = url;
    return ++this.versionRequete;
  }

  enregistrerSiCourante(version: number, nombre: string | null, detail: string | null): void {
    if (version === this.versionRequete) this.enregistrer(nombre, detail);
  }

  enregistrer(nombre: string | null, detail: string | null): void {
    const n = Number.parseInt(nombre ?? '', 10);
    if (!Number.isFinite(n) || n <= 0) {
      this.effacer();
      return;
    }
    this.etat.set({ nombre: n, detail: FacteursManquantsService.decoder(detail) });
  }

  effacer(): void {
    this.etat.set({ nombre: 0, detail: [] });
  }

  static decoder(detail: string | null): string[] {
    if (!detail) return [];
    return detail.split(';').filter(Boolean).map(partie => {
      try {
        return decodeURIComponent(partie);
      } catch {
        return partie;
      }
    });
  }
}
