import { CommonModule } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectorRef, Component, DestroyRef, ElementRef, inject, OnInit, ViewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ApiEndpoints } from '../../../services/api-endpoints';
import { AuthService } from '../../../services/auth.service';

interface EtatAnnuel {
  annee: number;
  nombreFacteurs: number;
  fichier: { nom: string; importeLe: string } | null;
  anneeEffective: number | null;
}

interface Difference {
  categorie: string;
  type: string;
  unite: string;
  ancienneValeur: number | null;
  nouvelleValeur: number | null;
  action: 'AJOUT' | 'MODIFICATION' | 'SUPPRESSION';
}

interface Apercu {
  etat: EtatAnnuel;
  nomFichier: string;
  empreinte: string;
  nombreFacteurs: number;
  ajouts: number;
  modifications: number;
  suppressions: number;
  differences: Difference[];
}

@Component({
  selector: 'app-facteurs-annuels',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './facteurs-annuels.component.html',
  styleUrls: ['./facteurs-annuels.component.scss']
})
export class FacteursAnnuelsComponent implements OnInit {
  private http = inject(HttpClient);
  private auth = inject(AuthService);
  private destroyRef = inject(DestroyRef);
  private cdr = inject(ChangeDetectorRef);
  @ViewChild('fichierInput', { static: true }) fichierInput!: ElementRef<HTMLInputElement>;
  @ViewChild('dialogue', { static: true }) dialogue!: ElementRef<HTMLDialogElement>;

  annee: number | null = new Date().getFullYear();
  etat?: EtatAnnuel;
  fichier?: File;
  apercu?: Apercu;
  charge = false;
  analyse = false;
  enregistre = false;
  erreur = '';
  message = '';
  private revision = 0;

  private get url() { return ApiEndpoints.Utilisateur.importerFichier(); }
  private get headers() { return { Authorization: 'Bearer ' + this.auth.getToken() }; }
  get anneeValide(): boolean {
    return this.annee !== null && Number.isInteger(this.annee) && this.annee >= 1900 && this.annee <= 9999;
  }

  ngOnInit(): void { this.changerAnnee(this.annee); }

  changerAnnee(annee: number | null): void {
    this.annee = annee;
    this.reinitialiserFichier();
    this.etat = undefined;
    this.message = '';
    this.erreur = '';
    const revision = ++this.revision;
    this.charge = false;
    if (!this.anneeValide) return;
    this.charge = true;
    this.http.get<EtatAnnuel>(this.url + '/' + annee, { headers: this.headers })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: etat => {
          if (revision !== this.revision) return;
          this.etat = etat;
          this.charge = false;
        },
        error: err => {
          if (revision !== this.revision) return;
          this.charge = false;
          this.afficherErreur(err);
        }
      });
  }

  choisirFichier(event: Event): void {
    ++this.revision;
    this.fichier = (event.target as HTMLInputElement).files?.[0];
    this.apercu = undefined;
    this.analyse = false;
    this.message = '';
    this.erreur = '';
  }

  private reinitialiserFichier(): void {
    this.fichier = undefined;
    this.apercu = undefined;
    this.analyse = false;
    this.fichierInput.nativeElement.value = '';
    if (this.dialogue.nativeElement.open) this.dialogue.nativeElement.close();
  }

  private formulaire(fichier: File, annee: number): FormData {
    const body = new FormData();
    body.append('file', fichier);
    body.append('annee', String(annee));
    return body;
  }

  previsualiser(): void {
    if (!this.etat || !this.fichier || !this.anneeValide || this.analyse || this.enregistre) return;
    const revision = ++this.revision;
    const body = this.formulaire(this.fichier, this.etat.annee);
    this.analyse = true;
    this.erreur = '';
    this.message = '';
    this.http.post<Apercu>(this.url + '/apercu', body, { headers: this.headers })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: apercu => {
          if (revision !== this.revision) return;
          this.analyse = false;
          this.apercu = apercu;
          this.etat = apercu.etat;
          this.cdr.detectChanges();
          this.dialogue.nativeElement.showModal();
        },
        error: err => {
          if (revision !== this.revision) return;
          this.analyse = false;
          this.afficherErreur(err);
        }
      });
  }

  annuler(): void {
    if (this.enregistre) return;
    this.apercu = undefined;
    this.dialogue.nativeElement.close();
  }

  echap(event: Event): void {
    event.preventDefault();
    this.annuler();
  }

  confirmer(): void {
    if (!this.apercu || !this.fichier || this.enregistre) return;
    const body = this.formulaire(this.fichier, this.apercu.etat.annee);
    body.append('empreinte', this.apercu.empreinte);
    this.enregistre = true;
    this.erreur = '';
    this.http.post<EtatAnnuel>(this.url + '/confirmer', body, { headers: this.headers })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: etat => {
          this.enregistre = false;
          this.etat = etat;
          this.reinitialiserFichier();
          this.message = `Référentiel ${etat.annee} enregistré : ${etat.nombreFacteurs} facteurs.`;
        },
        error: err => {
          this.enregistre = false;
          if (err.status === 409) {
            this.annuler();
            this.changerAnnee(this.annee);
          }
          this.afficherErreur(err);
        }
      });
  }

  private afficherErreur(err: HttpErrorResponse): void {
    this.erreur = typeof err.error === 'string' && err.error.trim()
      ? err.error : 'La demande a échoué. Réessayez après avoir vérifié la connexion.';
  }
}
