import { Component, EventEmitter, Input, OnInit, Output, inject } from '@angular/core';
import { CommonModule, registerLocaleData } from '@angular/common';
import localeFr from '@angular/common/locales/fr';
import { FormsModule } from '@angular/forms';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { finalize } from 'rxjs';
import { ApiEndpoints } from '../../services/api-endpoints';
import { AuthService } from '../../services/auth.service';

registerLocaleData(localeFr);

interface Cellule { adresse: string; valeur: number | boolean | string; formule: boolean }
interface Bilan {
  annee: number; salaries: number; etudiants: number; nomSource: string; total: number;
  secteurs: Record<string, number>; avertissements: string[]; erreurs: string[];
  postes: { nom: string; cellules: Cellule[] }[];
}
interface Champ { cle: string; source: string; unite: string; actuelle: number | null; proposee: number; conflit: boolean }
interface EtatChamp {
  modification: { source: string; avant: number | null; apres: number | null };
  actuelle: number | null; conflit: boolean; motif: string | null;
}
interface LigneHistorique { poste: string; source: string; description: string; listeOccupee: boolean }
interface EtatLigne { modification: { source: string }; conflit: boolean; motif: string | null }
interface ApercuSuppression {
  annee: number; etablissement: string; revision: string;
  journalDisponible: boolean; champs: EtatChamp[]; lignes: EtatLigne[];
}
interface SyntheseHistorique { bilanCarboneTotalGlobal: number | null; avertissementsCalcul: string[] }
interface ComparaisonSynthese { annee: number; revision: string; source: 'ARCHIVE' | 'RECALCUL'; archive: SyntheseHistorique; recalcul: SyntheseHistorique }
interface Apercu { anneeACreer: boolean; champs: Champ[]; lignes: LigneHistorique[]; etablissement: string; empreinte: string; existe: boolean; bilan: Bilan }

@Component({
  selector: 'app-import-historique', standalone: true, imports: [CommonModule, FormsModule],
  styleUrls: ['./import-historique.component.scss'],
  templateUrl: './import-historique.component.html'
})
export class ImportHistoriqueComponent implements OnInit {
  @Input() entiteId = 0;
  @Input() superAdmin = false;
  @Output() bilanModifie = new EventEmitter<void>();
  comparaison?: ComparaisonSynthese;
  erreurRecalcul = '';
  cibleRecalcul?: { entiteId: number; annee: number };
  suppression?: ApercuSuppression;
  cibleSuppression?: { entiteId: number; annee: number };
  annulerDonnees = false;
  erreurSuppression = '';
  get conflitsSuppression(): number {
    return (this.suppression?.champs.filter(c => c.conflit).length ?? 0) +
      (this.suppression?.lignes.filter(c => c.conflit).length ?? 0);
  }
  private http = inject(HttpClient);
  private auth = inject(AuthService);
  entites: {id: number; nom: string}[] = [];
  fichier?: File;
  apercu?: Apercu;
  private bilanAffiche?: Bilan;
  groupesAvertissements: { nom: string; messages: string[] }[] = [];

  get bilan(): Bilan | undefined { return this.bilanAffiche; }

  set bilan(valeur: Bilan | undefined) {
    this.bilanAffiche = valeur;
    const groupes = new Map<string, string[]>();
    for (const message of valeur?.avertissements ?? []) {
      const cellule = /^([^!]+)!([A-Z]+[0-9]+)\s*:\s*(.*)$/.exec(message);
      const nom = cellule ? cellule[1] : 'Classeur et référentiel';
      if (!groupes.has(nom)) groupes.set(nom, []);
      groupes.get(nom)!.push(cellule ? cellule[2] + ' — ' + cellule[3] : message);
    }
    this.groupesAvertissements = Array.from(groupes, ([nom, messages]) => ({ nom, messages }));
  }
  get nombreConflits(): number {
    return this.apercu?.champs.filter(c => c.conflit).length ?? 0;
  }

  annees: number[] = [];
  remplacements = new Set<string>();
  poste = '';
  message = '';
  occupe = false;
  private get headers() { return { Authorization: 'Bearer ' + this.auth.getToken() }; }
  private get url() { return ApiEndpoints.historiques(this.entiteId); }

  ngOnInit() {
    if (this.superAdmin) {
      this.http.get<typeof this.entites>(ApiEndpoints.Utilisateur.getAllEntiteNomId(), {headers:this.headers})
        .subscribe({next: e => this.entites=e, error: e => this.erreur(e)});
    }
    this.changerEntite();
  }
  changerEntite() {
    this.annees=[]; this.reinitialiser();
    if (!this.entiteId) return;
    this.occupe=true;
    this.http.get<number[]>(this.url,{headers:this.headers}).pipe(finalize(()=>this.occupe=false))
      .subscribe({next: a => this.annees=a, error: e=>this.erreur(e)});
  }
  reinitialiser() { this.remplacements.clear(); this.apercu=undefined; this.bilan=undefined; this.poste=''; this.message=''; }
  choisir(input: HTMLInputElement) { this.reinitialiser(); this.fichier=input.files?.[0]; }
  private erreur(e: HttpErrorResponse) {
    this.message=typeof e.error==='string' ? e.error : 'La demande a échoué (HTTP '+e.status+').';
  }
  analyser() {
    if(!this.fichier) return;
    this.reinitialiser(); this.occupe=true;
    const body=new FormData(); body.append('file',this.fichier);
    this.http.post<Apercu>(this.url+'/apercu',body,{headers:this.headers}).pipe(finalize(()=>this.occupe=false))
      .subscribe({next:a=>{ this.apercu=a; this.bilan=a.bilan; },error:e=>this.erreur(e)});
  }
  confirmer() {
    if(!this.apercu || !this.fichier || this.apercu.existe || this.apercu.bilan.erreurs.length) return;
    const body=new FormData(); body.append('file',this.fichier); body.append('empreinte',this.apercu.empreinte);
    for (const cle of this.remplacements) body.append("remplacer",cle);
    this.occupe=true;
    this.http.post<{annee:number}>(this.url+'/confirmer',body,{headers:this.headers})
      .pipe(finalize(()=>this.occupe=false)).subscribe({
        next:r=>{ this.annees=[r.annee,...this.annees]; this.apercu=undefined; this.message='Bilan historique enregistré.'; this.bilanModifie.emit(); },
        error:e=>{ if(e.status===409) this.apercu=undefined; this.erreur(e); }
      });
  }
  consulter(annee:number) {
    this.reinitialiser(); this.occupe=true;
    this.http.get<Bilan>(this.url+'/'+annee,{headers:this.headers}).pipe(finalize(()=>this.occupe=false))
      .subscribe({next:b=>this.bilan=b,error:e=>this.erreur(e)});
  }
  ouvrirSuppression(annee: number, dialogue: HTMLDialogElement) {
    if (this.occupe || !this.entiteId) return;
    this.suppression = undefined;
    this.annulerDonnees = false;
    this.erreurSuppression = '';
    const cible = { entiteId: this.entiteId, annee };
    this.cibleSuppression = cible;
    dialogue.showModal();
    this.chargerSuppression(cible);
  }

  private chargerSuppression(cible: { entiteId: number; annee: number }) {
    this.occupe = true;
    this.http.get<ApercuSuppression>(
      ApiEndpoints.historiques(cible.entiteId) + '/' + cible.annee + '/suppression',
      {headers: this.headers}).pipe(finalize(() => this.occupe = false))
      .subscribe({
        next: apercu => {
          if (this.cibleSuppression === cible) this.suppression = apercu;
        },
        error: e => this.erreurSuppression = this.texteErreurSuppression(e)
      });
  }

  private texteErreurSuppression(e: HttpErrorResponse): string {
    return typeof e.error === 'string' ? e.error : 'La demande a échoué (HTTP ' + e.status + ').';
  }

  fermerSuppression(dialogue: HTMLDialogElement) {
    if (!this.occupe) dialogue.close();
  }

  confirmerSuppression(dialogue: HTMLDialogElement) {
    const apercu = this.suppression;
    const cible = this.cibleSuppression;
    if (this.occupe || !apercu || !cible || cible.entiteId !== this.entiteId ||
        apercu.annee !== cible.annee ||
        (this.annulerDonnees && (!apercu.journalDisponible || this.conflitsSuppression > 0))) return;
    const annulation = this.annulerDonnees;
    this.erreurSuppression = '';
    this.occupe = true;
    this.http.delete<void>(ApiEndpoints.historiques(cible.entiteId) + '/' + cible.annee, {
      headers: this.headers,
      params: { revision: apercu.revision, annulerDonnees: String(annulation) }
    }).pipe(finalize(() => this.occupe = false)).subscribe({
      next: () => {
        dialogue.close();
        this.annees = this.annees.filter(a => a !== cible.annee);
        this.reinitialiser();
        this.message = annulation ? 'Import annulé et valeurs d’origine restaurées.' :
          'Archive supprimée. Les données métier sont conservées.';
        this.bilanModifie.emit();
      },
      error: e => {
        this.erreurSuppression = this.texteErreurSuppression(e);
        // Un aperçu conflictuel ne doit jamais pouvoir être confirmé à nouveau.
        if (e.status === 409 || e.status === 404) this.suppression = undefined;
      }
    });
  }

  ouvrirRecalcul(annee: number, dialogue: HTMLDialogElement) {
    if (this.occupe || !this.entiteId) return;
    this.comparaison = undefined;
    this.erreurRecalcul = '';
    const cible = { entiteId: this.entiteId, annee };
    this.cibleRecalcul = cible;
    dialogue.showModal();
    this.occupe = true;
    this.http.get<ComparaisonSynthese>(ApiEndpoints.historiques(cible.entiteId) + '/' + annee + '/recalcul',
      {headers: this.headers}).pipe(finalize(() => this.occupe = false)).subscribe({
        next: c => { if (this.cibleRecalcul === cible) this.comparaison = c; },
        error: e => this.erreurRecalcul = this.texteErreurSuppression(e)
      });
  }

  changerSource(source: 'ARCHIVE' | 'RECALCUL', dialogue: HTMLDialogElement) {
    const c = this.comparaison, cible = this.cibleRecalcul;
    if (this.occupe || !c || !cible || cible.entiteId !== this.entiteId || c.annee !== cible.annee || c.source === source) return;
    this.occupe = true;
    this.http.put<void>(ApiEndpoints.historiques(cible.entiteId) + '/' + cible.annee + '/source-synthese', null,
      {headers: this.headers, params: { source, revision: c.revision }}).pipe(finalize(() => this.occupe = false))
      .subscribe({
        next: () => { dialogue.close(); this.bilanModifie.emit(); this.message = source === 'ARCHIVE'
          ? 'Synthèse issue du classeur historique.' : 'Synthèse recalculée depuis les formulaires.'; },
        error: e => { this.erreurRecalcul = this.texteErreurSuppression(e); this.comparaison = undefined; }
      });
  }

  telecharger(annee:number) {
    this.http.get(this.url+'/'+annee+'/source',{headers:this.headers,responseType:'blob'}).subscribe({
      next:b=>{const a=document.createElement('a'); a.href=URL.createObjectURL(b);
        a.download='bilan-'+annee+'.xlsx'; a.click(); setTimeout(()=>URL.revokeObjectURL(a.href),1000);},
      error:e=>this.erreur(e)
    });
  }
}
