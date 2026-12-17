import { Component, ElementRef, EventEmitter, Input, OnChanges, OnInit, Output, SimpleChanges, ViewChild, inject } from '@angular/core';
import { CommonModule, registerLocaleData } from '@angular/common';
import localeFr from '@angular/common/locales/fr';
import { FormsModule } from '@angular/forms';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { finalize } from 'rxjs';
import { ApiEndpoints } from '../../services/api-endpoints';
import { AuthService } from '../../services/auth.service';

registerLocaleData(localeFr);

interface Cellule { adresse: string; valeur: number | boolean | string; formule: boolean }
interface EcartLecture { type: 'ONGLET' | 'APPROCHE' | 'ABSENT' | 'NON_REPRIS'; attendu: string | null; trouve: string | null; adresse: string | null; valeurs?: string | null }
interface RapportOnglet { onglet: string; source: string | null; statut: 'CONFORME' | 'REALIGNE' | 'ABSENT'; lignesDeplacees: number; colonnesDeplacees: number; ecarts: EcartLecture[]; aVerifier: boolean }
interface CorrespondanceLibelle { onglet: string; adresse: string; libelle: string }
interface Bilan {
  annee: number; salaries: number; etudiants: number; nomSource: string; total: number;
  details?: { valeurs: Record<string, number> };
  secteurs: Record<string, number>; avertissements: string[]; erreurs: string[];
  postes: { nom: string; cellules: Cellule[] }[];
  correspondances?: RapportOnglet[]; correspondancesAVerifier?: boolean;
}
interface Champ { cle: string; source: string; unite: string; actuelle: number | null; proposee: number; conflit: boolean }
interface EtatChamp {
  modification: { source: string; avant: number | null; apres: number | null };
  actuelle: number | null; conflit: boolean; motif: string | null;
}
interface LigneHistorique { poste: string; source: string; description: string; valeurs?: unknown[]; listeOccupee: boolean; statut?: string; existants?: string | null; motif?: string | null; differences?: {champ: string; actuelle: unknown; proposee: unknown}[] }
interface EtatLigne { modification: { source: string }; conflit: boolean; motif: string | null }
interface ApercuSuppression {
  annee: number; etablissement: string; revision: string;
  journalDisponible: boolean; champs: EtatChamp[]; lignes: EtatLigne[];
}
interface SyntheseHistorique { bilanCarboneTotalGlobal: number | null; avertissementsCalcul: string[] }
interface FacteurArchive { annee: number; categorie: string; type: string; unite: string; valeur: number; source: string }
interface PropositionFacteur { id: string; demande: {annee: number; categorie: string; type: string; unite: string | null}; facteur: FacteurArchive | null; constat: string }
interface ChoixSecteur {id: string; secteur: string; historique: number | null; recalcule: number | null; eligible: boolean; constat: string}
interface DecisionBilan {secteurs: {id: string; secteur: string; historique: number; retenue: number; recalcule: boolean}[]; effectif: number; auteur: string; date: string; motif: string}
interface ApercuComplement {revision: string; empreinte: string; groupes: {id: string; champs: Champ[]}[]; lignes: LigneHistorique[]; nomsManquants: string[]; avertissements: string[]}
interface ComparaisonSynthese {
  annee: number; revision: string; source: 'ARCHIVE' | 'RECALCUL' | 'RECONCILIE'; archive: SyntheseHistorique; recalcul: SyntheseHistorique;
  rapport: { secteurs: {secteur: string; historique: number | null; recalcule: number | null; ecart: number | null; constat: string}[];
    anomaliesExcel: string[]; donneesNonTransferees: string[]; blocages: string[]; activationPossible: boolean; contributions?: {secteur: string; source: string; constat: string; variation: number}[]; ecartsExpliques?: {secteur: string; variationExpliquee: number; residuel: number; expliqueNumeriquement: boolean}[] };
  facteurs: PropositionFacteur[];
  choixSecteurs?: ChoixSecteur[];
  empreinteSecteurs?: string;
  reconciliationBilan?: DecisionBilan | null;
  facteursValides: {facteur: FacteurArchive; auteur: string; date: string; motif: string}[];
}
type PosteScope = 'FUGITIVES' | 'DOMICILE_TRAVAIL' | 'DECHETS' | 'ACHATS' | 'IMMOBILISATIONS' | 'DEPLACEMENTS_PROFESSIONNELS' | 'AUTRES_EMISSIONS_INDIRECTES'
  | 'COMBUSTION' | 'MOTEUR_THERMIQUE' | 'ELECTRICITE' | 'RESEAU_CHALEUR' | 'ENERGIE_AMONT';
interface SecteurManuel { secteur: string; postes: {poste: PosteScope; libelle: string; scope: number}[] }
/** Ligne de répartition saisie à la main : montant oublié, onglet d'origine, poste de scope retenu. */
interface LigneManuelle { montant: number | null; secteur: string; poste: PosteScope | '' }
interface AffectationScope { secteur: string; poste: PosteScope; libelle: string; scope: number; avant: number | null;
  apres: number | null; delta: number; justification: string }
interface HypotheseScope { id: string; type: string; affectations: AffectationScope[]; variation: number;
  totalApres: number; ecartRestant: number; justification: string }
interface DecisionScope {
  action: 'VALIDER' | 'ANNULER' | 'REFUSER'; poste: PosteScope | null; montant: number; posteAvant: number | null; posteApres: number | null;
  totalAvant: number | null; totalApres: number | null; motif: string; auteur: string; date: string;
  hypotheseId?: string | null; affectations?: AffectationScope[] | null;
}
interface ApercuReconciliation {
  annee: number; revision: string; source: 'ARCHIVE' | 'RECALCUL' | 'RECONCILIE';
  proposition: { totalSecteurs: number; totalScopes: number | null; ecart: number | null;
    hypotheses: HypotheseScope[]; diagnostics: {secteur: string; montant: number; constat: string}[];
    limiteAtteinte: boolean; eligible: boolean; message: string };
  journal: DecisionScope[]; active: DecisionScope | null;
  secteursManuels?: SecteurManuel[]; saisieManuellePossible?: boolean;
}
interface Apercu { facteursVerifies?: FacteurArchive[]; facteursClasseur?: FacteurArchive[]; reprisesSures?: string[]; anneeACreer: boolean; champs: Champ[]; lignes: LigneHistorique[]; etablissement: string; empreinte: string; existe: boolean; bilan: Bilan; propositionScopes?: ApercuReconciliation["proposition"] }

@Component({
  selector: 'app-import-historique', standalone: true, imports: [CommonModule, FormsModule],
  styleUrls: ['./import-historique.component.scss'],
  templateUrl: './import-historique.component.html'
})
export class ImportHistoriqueComponent implements OnInit, OnChanges {
  @Input() entiteId = 0;
  @Input() superAdmin = false;
  @Output() bilanModifie = new EventEmitter<void>();
  /** Établissement choisi dans ce panneau : le tableau de bord le suit (liaison [(entiteId)]). */
  @Output() entiteIdChange = new EventEmitter<number>();
  @ViewChild('source') private champFichier?: ElementRef<HTMLInputElement>;
  comparaison?: ComparaisonSynthese;
  facteursSelectionnes = new Set<string>();
  motifFacteurs = '';
  confirmerValeursFacteurs = false;
  selectionFacteur(id: string, checked: boolean) {
    if (checked) this.facteursSelectionnes.add(id); else this.facteursSelectionnes.delete(id);
  }
  validerFacteurs() {
    const c=this.comparaison, cible=this.cibleRecalcul;
    if(this.occupe || !c || !cible || cible.entiteId!==this.entiteId || cible.annee!==c.annee ||
       !this.facteursSelectionnes.size || !this.motifFacteurs.trim() || !this.confirmerValeursFacteurs)return;
    this.occupe=true;this.erreurRecalcul='';
    this.http.post<ComparaisonSynthese>(ApiEndpoints.historiques(cible.entiteId)+'/'+cible.annee+'/facteurs-recalcul',
      {revision:c.revision,ids:[...this.facteursSelectionnes],motif:this.motifFacteurs.trim(),confirmer:true},
      {headers:this.headers}).pipe(finalize(()=>this.occupe=false)).subscribe({
        next:r=>{this.comparaison=r;this.resetComplement();this.resetBilan();this.afficherComplement=false;this.facteursSelectionnes.clear();this.motifFacteurs='';this.confirmerValeursFacteurs=false;this.bilanModifie.emit();},
        error:e=>{this.erreurRecalcul=this.texteErreurSuppression(e);this.comparaison=undefined;}
      });
  }
  complement?: ApercuComplement;
  afficherComplement = false;
  nomsComplement: Record<string,string> = {};
  groupesComplement = new Set<string>();
  listesComplement = new Set<string>();
  secteursChoisis = new Set<string>();
  motifComplement = '';
  motifBilan = '';
  confirmationComplement = false;
  confirmationBilan = false;

  selection(set: Set<string>, id: string, checked: boolean) {
    if (checked) set.add(id); else set.delete(id);
  }
  get categoriesComplement(): string[] {
    return [...new Set(this.complement?.lignes.map(l=>l.poste) ?? [])];
  }
  /** Lignes et inventaires du complément, calculés une fois par aperçu (et non à chaque rafraîchissement de l'écran). */
  private cacheComplement?: { source: ApercuComplement; lignes: Map<string, LigneHistorique[]>; inventaires: Map<string, string[]>; diagnostics?: {titre: string; messages: string[]}[] };
  private get cache() {
    const a = this.complement;
    if (!a) return undefined;
    if (this.cacheComplement?.source !== a) this.cacheComplement = { source: a, lignes: new Map(), inventaires: new Map() };
    return this.cacheComplement;
  }
  lignesComplement(categorie: string): LigneHistorique[] {
    const cache = this.cache;
    if (!cache) return [];
    let lignes = cache.lignes.get(categorie);
    if (!lignes) { lignes = this.complement!.lignes.filter(l => l.poste === categorie); cache.lignes.set(categorie, lignes); }
    return lignes;
  }
  listeBloquee(categorie: string): boolean {
    const lignes=this.lignesComplement(categorie);
    return this.rapprochement(categorie)?lignes.every(l=>l.listeOccupee):lignes.some(l=>l.listeOccupee);
  }
  rapprochement(categorie: string): boolean {
    return ['AUTO','FUGITIVES','NUMERIQUE','ENTRETIENS','VOYAGES','BATIMENTS','PARKINGS','MOBILIER'].includes(categorie);
  }
  statutLigne(l: LigneHistorique): string {
    if(l.statut==='DEJA_PRESENT')return 'Déjà présent — conservé';
    if(l.statut==='CONFLIT')return l.motif ?? 'Identité existante / ambiguë — vérifier le formulaire';
    return l.listeOccupee?'Bloqué':'À ajouter';
  }
  valeurComparaison(v: unknown): string {
    return v==null?'—':typeof v==='number'?new Intl.NumberFormat('fr-FR',{maximumFractionDigits:6}).format(v):typeof v==='boolean'?(v?'Oui':'Non'):String(v);
  }
  libelleDifference(champ: string): string {return champ.replace(/_/g,' ');}
  /**
   * Groupes calculés une fois par aperçu : un nouveau tableau d'objets à chaque rafraîchissement fait recréer la liste
   * par *ngFor, ce qui relance le rafraîchissement en boucle et bloque l'onglet du navigateur.
   */
  get diagnosticsComplement(): {titre: string; messages: string[]}[] {
    const cache = this.cache;
    if (!cache) return [];
    return cache.diagnostics ??= this.grouperDiagnostics(cache.source.avertissements ?? []);
  }
  private grouperDiagnostics(avertissements: string[]): {titre: string; messages: string[]}[] {
    const groupes=new Map<string,string[]>();
    for(const m of avertissements){
      const titre=m.includes('erreur Excel')?'Erreurs Excel':m.includes('non transfér')||m.includes('non import')||m.includes('conservée dans le classeur')?'Données à compléter ou non transférées':'Informations et vérifications';
      if(!groupes.has(titre))groupes.set(titre,[]);
      groupes.get(titre)!.push(m);
    }
    return Array.from(groupes,([titre,messages])=>({titre,messages}));
  }
  inventaire(categorie: string): string[] {
    const cache = this.cache;
    if (!cache) return [];
    let lignes = cache.inventaires.get(categorie);
    if (!lignes) { lignes = this.lireInventaire(categorie); cache.inventaires.set(categorie, lignes); }
    return lignes;
  }
  private lireInventaire(categorie: string): string[] {
    const contenu=this.lignesComplement(categorie).find(l=>l.existants)?.existants;
    if(!contenu)return [];
    const pays=new Map<unknown,string>();
    if(categorie==='VOYAGES') for(const x of this.lignesComplement(categorie)) if(!pays.has(x.valeurs?.[0])) pays.set(x.valeurs?.[0], x.description.split(' · ')[0]);
    return contenu.split('\n').map(l=>{
      try {
        const e=JSON.parse(l);
        if(categorie==='AUTO') return 'ID '+e.id+' · '+e.modele_ou_immatriculation+' · '+e.nombre_vehicules_identiques+' véhicule(s) · '+e.nombre_kilometres_par_voiture_moyen+' km/an';
        if(categorie==='FUGITIVES') return 'ID '+e.id+' · '+e.description_machine+' · '+e.quantite_fluide_kg+' kg · '+(e.taux_de_fuite_connu ? 'taux réel '+e.taux_de_fuite+' %' : 'taux théorique');
        if(categorie==='PARKINGS') return 'ID '+e.id+' · '+e.nom_ou_adresse+' · '+e.date_construction+' · '+(e.nombrem2 ?? 'surface inconnue')+' · '+(e.emissions_ges_reelles ?? '—')+' tCO₂e/an';
        if(categorie==='MOBILIER') return 'ID '+e.id+' · type '+e.valeur_enum_mobilier+' · '+e.quantite+' · '+e.date_ajout;
        if(categorie==='BATIMENTS') return 'ID '+e.id+' · '+e.nom_ou_adresse+' · '+e.date_construction+' · '+e.surface_enm2+' m²';
        if(categorie==='VOYAGES') {
          const nomPays=pays.get(e.valeur_enum_mob_internationale_pays) ?? ('Pays (code '+e.valeur_enum_mob_internationale_pays+')');
          return 'ID '+e.id+' · '+nomPays+
            ' · Pros : '+(e.pros_avion ?? 0)+' avion / '+(e.pros_train ?? 0)+' train'+
            ' · Stages : '+(e.stages_etudiants_avion ?? 0)+' avion / '+(e.stages_etudiants_train ?? 0)+' train'+
            ' · Semestres : '+(e.semestres_etudiants_avion ?? 0)+' avion / '+(e.semestres_etudiants_train ?? 0)+' train'+
            ' · Formation continue : '+(e.formation_continue_avion ?? 0)+' avion / '+(e.formation_continue_train ?? 0)+' train';
        }
        const equipements=['Écran','Enceintes','Imprimante jet d’encre','Imprimante laser','Ordinateur fixe','Ordinateur fixe haute performance','Ordinateur portable','Photocopieurs','Smartphone','Tablette','Télévision 30-49 pouces','Télévision 55 pouces','Écran publicitaire','Vidéoprojecteurs','Baie de disques','Modem','Racks','Serveur','Switch/routeur/firewall','Autre numérique en €'];
        const batiments=['Bureaux','Enseignement','Équipement sportif','Hôpital','Logement collectif','Restauration','Autre','Non applicable'];
        const travaux=['Voirie','Fondations/infrastructures','Superstructures/maçonnerie','Couverture/étanchéité','Cloisonnement/doublage','Façades/menuiseries','Revêtements sols/murs','Chauffage, ventilation, climatisation','Sanitaires','Électricité','Communication'];
        return categorie==='NUMERIQUE'
          ? 'ID '+e.id+' · '+(equipements[e.valeur_enum_equipement] ?? e.valeur_enum_equipement)+' · '+e.nombre+(e.valeur_enum_equipement===19?' €':' unités')+' · '+e.duree_amortissement+' ans'
          : 'ID '+e.id+' · '+e.nom_adresse+' · '+e.date_travaux+' · '+(batiments[e.valeur_enum_type_batiment] ?? e.valeur_enum_type_batiment)+' · '+(travaux[e.valeur_enum_type_travaux] ?? e.valeur_enum_type_travaux)+' · '+e.surface_concernee+' m² · '+e.duree_amortissement+' ans';
      }catch{return l;}
    });
  }
  get totalReconciliation(): number | null {
    const lignes=this.comparaison?.choixSecteurs;
    if(!lignes?.length)return null;
    const montants=lignes.map(l=>this.secteursChoisis.has(l.id)?l.recalcule:l.historique);
    return montants.some(v=>v==null)?null:montants.reduce<number>((a,v)=>a+(v??0),0);
  }
  get totalDecision(): number | null {
    return this.comparaison?.reconciliationBilan?.secteurs.reduce((a,v)=>a+v.retenue,0) ?? null;
  }
  private resetComplement() {
    this.complement=undefined;this.groupesComplement.clear();this.listesComplement.clear();
    this.confirmationComplement=false;
  }
  private resetBilan() {
    this.secteursChoisis.clear();this.motifBilan='';this.confirmationBilan=false;
  }
  ouvrirComplement() {
    this.afficherComplement=true;this.nomsComplement={};this.motifComplement='';
    this.chargerComplement();
  }
  modifierNom(source: string, nom: string) {
    this.nomsComplement[source]=nom;
    this.groupesComplement.clear();this.listesComplement.clear();
    this.confirmationComplement=false;
    // L'empreinte ne couvre pas les nouveaux noms tant que l'aperçu n'est pas renouvelé.
    this.complementSale=true;
  }
  complementSale=false;
  chargerComplement() {
    const c=this.comparaison, cible=this.cibleRecalcul;
    if(this.occupe||!c||!cible||cible.entiteId!==this.entiteId||cible.annee!==c.annee)return;
    this.resetComplement();this.erreurRecalcul='';this.occupe=true;
    const noms=Object.fromEntries(Object.entries(this.nomsComplement).filter(([_,v])=>v.trim()).map(([k,v])=>[k,v.trim()]));
    this.http.post<ApercuComplement>(ApiEndpoints.historiques(cible.entiteId)+'/'+cible.annee+'/complement/apercu',noms,{headers:this.headers})
      .pipe(finalize(()=>this.occupe=false)).subscribe({
        next:r=>{if(this.cibleRecalcul===cible){this.complement=r;this.complementSale=false;}},
        error:e=>this.erreurRecalcul=this.texteErreurSuppression(e)
      });
  }
  confirmerComplement() {
    const c=this.comparaison, a=this.complement, cible=this.cibleRecalcul;
    if(this.occupe||!c||!a||!cible||cible.entiteId!==this.entiteId||cible.annee!==c.annee||a.revision!==c.revision||
      this.complementSale||!this.confirmationComplement||!this.motifComplement.trim()||(!this.groupesComplement.size&&!this.listesComplement.size))return;
    this.occupe=true;this.erreurRecalcul='';
    const noms=Object.fromEntries(Object.entries(this.nomsComplement).filter(([_,v])=>v.trim()).map(([k,v])=>[k,v.trim()]));
    this.http.post<ComparaisonSynthese>(ApiEndpoints.historiques(cible.entiteId)+'/'+cible.annee+'/complement/confirmer',
      {revision:a.revision,empreinte:a.empreinte,groupes:[...this.groupesComplement],listes:[...this.listesComplement],noms,motif:this.motifComplement.trim(),confirmer:true},
      {headers:this.headers}).pipe(finalize(()=>this.occupe=false)).subscribe({
        next:r=>{if(this.cibleRecalcul===cible){this.comparaison=r;this.resetComplement();this.resetBilan();this.facteursSelectionnes.clear();
          this.afficherComplement=false;this.bilanModifie.emit();}},
        error:e=>{this.erreurRecalcul=this.texteErreurSuppression(e);this.resetComplement();}
      });
  }
  confirmerBilan() {
    const c=this.comparaison, cible=this.cibleRecalcul;
    if(this.occupe||!c||!cible||cible.entiteId!==this.entiteId||cible.annee!==c.annee||!c.empreinteSecteurs||
      !this.confirmationBilan||!this.motifBilan.trim()||!this.secteursChoisis.size||this.secteursChoisis.size>=10)return;
    this.occupe=true;this.erreurRecalcul='';
    this.http.post<ComparaisonSynthese>(ApiEndpoints.historiques(cible.entiteId)+'/'+cible.annee+'/reconciliation-bilan',
      {revision:c.revision,empreinte:c.empreinteSecteurs,secteurs:[...this.secteursChoisis],motif:this.motifBilan.trim(),confirmer:true},
      {headers:this.headers}).pipe(finalize(()=>this.occupe=false)).subscribe({
        next:r=>{if(this.cibleRecalcul===cible){this.comparaison=r;this.resetBilan();this.resetComplement();this.afficherComplement=false;
          this.bilanModifie.emit();}},
        error:e=>{this.erreurRecalcul=this.texteErreurSuppression(e);this.comparaison=undefined;}
      });
  }
  reconciliation?: ApercuReconciliation;
  cibleReconciliation?: { entiteId: number; annee: number };
  erreurReconciliation = '';
  hypotheseScope = '';
  motifScope = '';
  absenceDoubleComptage = false;
  lignesManuelles: LigneManuelle[] = [];
  /** Vrai pendant la modification d'une correction déjà active : la nouvelle répartition la remplacera. */
  modeRemplacement = false;

  /** Rouvre les lignes de la correction active pour les corriger ou en ajouter. */
  modifierRepartition() {
    const r = this.reconciliation;
    if (!r?.active || !r.saisieManuellePossible) return;
    const connus = new Set((r.secteursManuels ?? []).map(x => x.secteur));
    this.lignesManuelles = (r.active.affectations ?? []).map(a => ({
      montant: a.delta, secteur: connus.has(a.secteur) ? a.secteur : '',
      poste: connus.has(a.secteur) && this.postesManuels(a.secteur).some(p => p.poste === a.poste) ? a.poste : ''
    }));
    if (!this.lignesManuelles.length) this.ajouterLigneManuelle();
    this.modeRemplacement = true; this.absenceDoubleComptage = false; this.hypotheseScope = '';
  }
  abandonnerModification() { this.modeRemplacement = false; this.lignesManuelles = []; }

  /** Répartition manuelle de l'écart : on peut ajouter autant de lignes que d'oublis retrouvés (20 au plus). */
  ajouterLigneManuelle() {
    if (this.lignesManuelles.length >= 20) return;
    this.hypotheseScope = '';
    this.lignesManuelles.push({ montant: null, secteur: '', poste: '' });
  }
  retirerLigneManuelle(i: number) { this.lignesManuelles.splice(i, 1); }
  postesManuels(secteur: string): SecteurManuel['postes'] {
    return this.reconciliation?.secteursManuels?.find(s => s.secteur === secteur)?.postes ?? [];
  }
  changerSecteurManuel(l: LigneManuelle, secteur: string) {
    l.secteur = secteur;
    l.poste = this.postesManuels(secteur)[0]?.poste ?? '';
  }
  get totalManuel(): number {
    return Math.round(this.lignesManuelles.reduce((t, l) => t + (Number.isFinite(l.montant) ? l.montant! : 0), 0) * 1e6) / 1e6;
  }
  get resteManuel(): number | null {
    const ecart = this.reconciliation?.proposition.ecart;
    return ecart == null ? null : Math.round((ecart - this.totalManuel) * 1e6) / 1e6;
  }
  /** Lignes complètes, montants non nuls ; partielle ou au-delà de l'écart, mais sans jamais l'agrandir. */
  get repartitionValide(): boolean {
    const ecart = this.reconciliation?.proposition.ecart;
    if (ecart == null || !this.lignesManuelles.length) return false;
    const completes = this.lignesManuelles.every(l => l.montant != null && Number.isFinite(l.montant) && Math.abs(l.montant) >= 0.01
      && !!l.secteur && !!l.poste);
    return completes && Math.abs(ecart - this.totalManuel) <= Math.abs(ecart) + 0.01;
  }

  get ecartScopesImport(): number | null {
    const b = this.apercu?.bilan;
    const scopes = b?.details?.valeurs?.['bilanCarboneTotalScope'];
    return b && scopes != null ? b.total - scopes : null;
  }
  get optionScope(): HypotheseScope | undefined {
    return this.reconciliation?.proposition.hypotheses.find(o => o.id === this.hypotheseScope);
  }
  libelleScope(poste: PosteScope | null): string {
    const labels: Record<PosteScope,string> = {
      FUGITIVES:'Émissions fugitives', DOMICILE_TRAVAIL:'Déplacements domicile-travail', DECHETS:'Déchets',
      ACHATS:'Achats', IMMOBILISATIONS:'Immobilisations', DEPLACEMENTS_PROFESSIONNELS:'Déplacements professionnels',
      AUTRES_EMISSIONS_INDIRECTES:'Autres émissions indirectes', COMBUSTION:'Combustion (sources fixes)',
      MOTEUR_THERMIQUE:'Sources mobiles à moteur thermique', ELECTRICITE:'Électricité', RESEAU_CHALEUR:'Vapeur, chaleur, froid',
      ENERGIE_AMONT:'Énergie non incluse (amont)'
    };
    return poste ? labels[poste] : 'Plusieurs postes';
  }
  libelleHypothese(h: HypotheseScope): string {
    return h.affectations.map(a => a.secteur + ' → ' + a.libelle + ' (scope ' + a.scope + ')').join(' ; ');
  }
  libelleType(type: string): string {
    switch(type) {
      case "OMISSION_FORMULE_VERIFIEE": return "Omission détectée dans les formules du classeur";
      case 'EXCES_POTENTIEL': return 'Excès / doublon potentiel';
      case 'TRANSFERT_OU_COMPENSATION': return 'Transfert ou compensation';
      case 'OMISSIONS_MULTIPLES': return 'Omissions multiples';
      default: return 'Omission ou écart partiel';
    }
  }
  ouvrirReconciliation(annee: number, dialogue: HTMLDialogElement) {
    if (this.occupe || !this.entiteId) return;
    const cible = { entiteId: this.entiteId, annee };
    this.cibleReconciliation = cible;
    this.reconciliation = undefined;
    this.erreurReconciliation = '';
    this.hypotheseScope = '';
    this.motifScope = '';
    this.absenceDoubleComptage = false;
    this.lignesManuelles = [];
    this.modeRemplacement = false;
    dialogue.showModal();
    this.occupe = true;
    this.http.get<ApercuReconciliation>(ApiEndpoints.historiques(cible.entiteId) + '/' + annee + '/reconciliation-scopes',
      {headers: this.headers}).pipe(finalize(() => this.occupe = false)).subscribe({
        next: r => {
          if (this.cibleReconciliation === cible && this.entiteId === cible.entiteId) {
            this.reconciliation = r;
          }
        },
        error: e => this.erreurReconciliation = this.texteErreurSuppression(e)
      });
  }
  confirmerReconciliation(annuler: boolean, dialogue: HTMLDialogElement, refuser = false) {
    const r = this.reconciliation, cible = this.cibleReconciliation;
    const manuelle = !annuler && !refuser && this.lignesManuelles.length > 0;
    const remplacer = manuelle && this.modeRemplacement && !!r?.active;
    if (this.occupe || !r || !cible || cible.entiteId !== this.entiteId || cible.annee !== r.annee ||
        !this.motifScope.trim() || (annuler ? !r.active : refuser ? !!r.active :
          (!!r.active && !remplacer) || !this.absenceDoubleComptage || (manuelle ? !this.repartitionValide : !this.optionScope))) return;
    this.occupe = true;
    this.erreurReconciliation = '';
    this.http.post<ApercuReconciliation>(ApiEndpoints.historiques(cible.entiteId) + '/' + cible.annee + '/reconciliation-scopes',
      { revision: r.revision, hypotheseId: annuler || manuelle ? null : this.hypotheseScope || null, motif: this.motifScope.trim(),
        confirmerAbsenceDoubleComptage: this.absenceDoubleComptage, annuler, refuser,
        ...(manuelle ? { lignes: this.lignesManuelles.map(l => ({ secteur: l.secteur, poste: l.poste, montant: l.montant })) } : {}),
        ...(remplacer ? { remplacer: true } : {}) },
      {headers: this.headers}).pipe(finalize(() => this.occupe = false)).subscribe({
        next: a => {
          this.reconciliation = a; this.motifScope = ''; this.absenceDoubleComptage = false; this.hypotheseScope = ''; this.lignesManuelles = [];
          this.modeRemplacement = false;
          this.message = remplacer ? 'Répartition modifiée : l’ancienne correction est annulée et la nouvelle appliquée (journal conservé).' : refuser ? 'Refus enregistré. Les valeurs du classeur sont conservées.' : annuler ? 'Réconciliation annulée. Les scopes historiques d’origine sont à nouveau utilisés.' :
            'Réconciliation enregistrée. Le classeur original reste inchangé.';
          this.bilanModifie.emit();
        },
        // Une saisie refusée (400/422) reste à l'écran pour être corrigée ; un bilan modifié entre-temps (409) doit être rechargé.
        error: e => { this.erreurReconciliation = this.texteErreurSuppression(e); if (e.status === 409 || e.status === 404) this.reconciliation = undefined; }
      });
  }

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
  get nombreFacteursClasseur(): number {
    return (this.apercu?.facteursVerifies?.length ?? 0) + (this.apercu?.facteursClasseur?.length ?? 0);
  }
  /** Synthèse de la reprise : ce qui part tel quel, ce qu'il faut relire, ce qui demande une action. */
  get synthese(): {pretes: number; aVerifier: number; aCompleter: number} | null {
    const a = this.apercu;
    if (!a) return null;
    const champs = a.champs ?? [], lignes = a.lignes ?? [];
    const conflitsNonRepris = champs.filter(c => c.conflit && !this.remplacements.has(c.cle)).length;
    const repris = champs.length - conflitsNonRepris;
    const lignesPretes = lignes.filter(l => !l.listeOccupee).length;
    return {
      pretes: repris + lignesPretes + (this.prioriteClasseur ? this.nombreFacteursClasseur : 0),
      aVerifier: conflitsNonRepris + (a.bilan?.avertissements?.length ?? 0),
      aCompleter: lignes.length - lignesPretes + (a.bilan?.erreurs?.length ?? 0)
    };
  }

  get nombreConflits(): number {
    return this.apercu?.champs.filter(c => c.conflit).length ?? 0;
  }

  annees: number[] = [];
  prioriteClasseur = true;
  reprisesZero: Champ[] = [];

  private preparerImport(a: Apercu) {
    this.apercu = a;
    this.bilan = a.bilan;
    // Un zéro peut aussi être intentionnel. La sélection est visible et réversible.
    const sures = new Set(a.reprisesSures ?? []);
    // Groupes entièrement vides dans les formulaires (calculés par le back) + champs simples connus.
    this.reprisesZero = a.champs.filter(c => c.conflit && sures.has(c.cle) || c.conflit && c.actuelle === 0 && c.proposee > 0
      && (['SALARIES', 'ETUDIANTS', 'CHAUFFAGE', 'ELECTRICITE', 'EAU'].includes(c.cle)
        || /^MOBILITE DOM-TRAV![BC]\d+$/.test(c.cle) && c.unite === 'km'
        || /^ACHATS!D\d+$/.test(c.cle) && c.unite === '€'));
    for (const c of this.reprisesZero) this.remplacements.add(c.cle);
  }

  private comparerApresImport(entite: number, annee: number) {
    const message = 'Bilan ' + annee + ' enregistré. ';
    this.message = message + 'Vérification du recalcul en cours…';
    this.http.get<ComparaisonSynthese>(ApiEndpoints.historiques(entite) + '/' + annee + '/recalcul',
      {headers: this.headers}).subscribe({
      next: c => {
        if (this.entiteId !== entite || this.apercu || this.bilan?.annee !== annee) return;
        this.message = message + (c.rapport.activationPossible
          ? 'Recalcul disponible. Le classeur reste actif.'
          : 'Le classeur reste actif. Consultez « Comparer / recalculer » pour examiner les écarts.');
      },
      error: () => {
        if (this.entiteId === entite && !this.apercu && this.bilan?.annee === annee)
          this.message = message + 'Comparaison indisponible. Relancez « Comparer / recalculer ».';
      }
    });
  }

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
  /** Le tableau de bord change d'établissement : la liste des bilans doit suivre, sans attendre un aller-retour. */
  ngOnChanges(changes: SimpleChanges) {
    const c = changes['entiteId'];
    if (c && !c.firstChange && c.previousValue !== c.currentValue) this.changerEntite();
  }
  /** Choix dans le panneau (super admin) : recharger et prévenir le tableau de bord. */
  choisirEntite(id: number) {
    this.entiteId = id;
    this.changerEntite();
    this.entiteIdChange.emit(id);
  }
  changerEntite() {
    this.annees=[]; this.reinitialiser(); this.viderFichier();
    if (!this.entiteId) return;
    const entite = this.entiteId;
    this.occupe=true;
    this.http.get<number[]>(this.url,{headers:this.headers}).pipe(finalize(()=>this.occupe=false))
      // Une réponse arrivée après un autre changement d'établissement est ignorée.
      .subscribe({next: a => { if (this.entiteId === entite) this.annees=a; }, error: e=>this.erreur(e)});
  }
  /** Liste relue depuis le serveur (après un import ou une suppression). */
  rafraichirAnnees() {
    const entite = this.entiteId;
    if (!entite) return;
    this.http.get<number[]>(this.url,{headers:this.headers})
      .subscribe({next: a => { if (this.entiteId === entite) this.annees=a; }, error: () => {}});
  }
  private viderFichier() {
    this.fichier = undefined;
    if (this.champFichier?.nativeElement) this.champFichier.nativeElement.value = '';
  }
  reinitialiser() { this.prioriteClasseur=true; this.reprisesZero=[]; this.remplacements.clear(); this.apercu=undefined; this.bilan=undefined; this.poste=''; this.message=''; this.lectureVerifiee=false; }
  choisir(input: HTMLInputElement) { this.reinitialiser(); this.correspondances.clear(); this.fichier=input.files?.[0]; }

  /** Lecture du classeur recalé sur le modèle : correspondances proposées par l'utilisateur, clé « onglet|libellé lu ». */
  correspondances = new Map<string, CorrespondanceLibelle>();
  lectureVerifiee = false;
  get ongletsLecture(): RapportOnglet[] {
    return (this.apercu?.bilan.correspondances ?? []).filter(o => o.statut !== 'CONFORME' || o.ecarts.some(e => e.type !== 'ABSENT'));
  }
  ecartsLecture(o: RapportOnglet, type: EcartLecture['type']): EcartLecture[] { return o.ecarts.filter(e => e.type === type); }
  libelleOnglet(o: RapportOnglet): string {
    return o.statut === 'ABSENT' ? 'Absent du classeur' : o.statut === 'CONFORME' ? 'Conforme'
      : 'Recalé (' + o.lignesDeplacees + ' ligne(s), ' + o.colonnesDeplacees + ' colonne(s) déplacées)';
  }
  cleCorrespondance(o: RapportOnglet, e: EcartLecture): string { return o.onglet + '|' + (e.trouve ?? ''); }
  cibleCorrespondance(o: RapportOnglet, e: EcartLecture): string { return this.correspondances.get(this.cleCorrespondance(o, e))?.adresse ?? ''; }
  associer(o: RapportOnglet, e: EcartLecture, adresse: string) {
    const cle = this.cleCorrespondance(o, e);
    if (!adresse || !e.trouve) this.correspondances.delete(cle);
    else this.correspondances.set(cle, { onglet: o.onglet, adresse, libelle: e.trouve });
  }
  private ajouterCorrespondances(body: FormData) {
    if (this.correspondances.size) body.append('correspondances', JSON.stringify([...this.correspondances.values()]));
  }
  relancerAvecCorrespondances() { this.analyser(true); }
  private erreur(e: HttpErrorResponse) {
    this.message=typeof e.error==='string' ? e.error : 'La demande a échoué (HTTP '+e.status+').';
  }
  analyser(garderCorrespondances = false) {
    if(!this.fichier) return;
    if (!garderCorrespondances) this.correspondances.clear();
    this.reinitialiser(); this.occupe=true;
    const body=new FormData(); body.append('file',this.fichier);
    this.ajouterCorrespondances(body);
    this.http.post<Apercu>(this.url+'/apercu',body,{headers:this.headers}).pipe(finalize(()=>this.occupe=false))
      .subscribe({next:a=>{ this.preparerImport(a); },error:e=>this.erreur(e)});
  }
  confirmer(dialogue?: HTMLDialogElement) {
    if(!this.apercu || !this.fichier || this.apercu.existe || this.apercu.bilan.erreurs.length) return;
    if(this.apercu.bilan.correspondancesAVerifier && !this.lectureVerifiee) return;
    const ecart = this.ecartScopesImport;
    const entiteImport = this.entiteId;
    const ouvrir = !!this.apercu.propositionScopes?.eligible || (ecart != null && Math.abs(ecart) > 0.01);
    let nouvelAn: number | undefined;
    const body=new FormData(); body.append('file',this.fichier); body.append('empreinte',this.apercu.empreinte);
    if (this.prioriteClasseur && this.nombreFacteursClasseur)
      body.append('prioriteClasseur','true');
    for (const cle of this.remplacements) body.append("remplacer",cle);
    this.ajouterCorrespondances(body);
    if (this.lectureVerifiee) body.append('correspondancesVerifiees','true');
    this.occupe=true;
    this.http.post<{annee:number}>(this.url+'/confirmer',body,{headers:this.headers})
      .pipe(finalize(()=>{ this.occupe=false; if (ouvrir && nouvelAn != null && dialogue && this.entiteId === entiteImport) this.ouvrirReconciliation(nouvelAn,dialogue); })).subscribe({
        next:r=>{ nouvelAn=r.annee; if (this.entiteId === entiteImport) { this.annees=[r.annee,...this.annees.filter(a=>a!==r.annee)]; this.rafraichirAnnees(); }
          this.apercu=undefined; this.viderFichier(); this.comparerApresImport(entiteImport,r.annee); this.bilanModifie.emit(); },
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
    this.resetComplement();this.resetBilan();this.afficherComplement=false;
    this.facteursSelectionnes.clear(); this.motifFacteurs=''; this.confirmerValeursFacteurs=false;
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
    if (this.occupe || !c || !cible || cible.entiteId !== this.entiteId || c.annee !== cible.annee || c.source === source || (source === 'RECALCUL' && !c.rapport.activationPossible)) return;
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
