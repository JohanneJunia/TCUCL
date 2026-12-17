import { SimpleChange } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ImportHistoriqueComponent } from './import-historique.component';
import { ApiEndpoints } from '../../services/api-endpoints';
import { AuthService } from '../../services/auth.service';

describe('ImportHistoriqueComponent — suppression', () => {
  let fixture: ComponentFixture<ImportHistoriqueComponent>;
  let component: ImportHistoriqueComponent;
  let http: HttpTestingController;
  let dialogue: jasmine.SpyObj<HTMLDialogElement>;
  const url = ApiEndpoints.historiques(2);
  const apercu = {
    annee: 2025, etablissement: 'Faculté Test', revision: 'revision-1',
    journalDisponible: true, champs: [], lignes: []
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ImportHistoriqueComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { getToken: () => 'test' } }
      ]
    });
    fixture = TestBed.createComponent(ImportHistoriqueComponent);
    component = fixture.componentInstance;
    component.entiteId = 2;
    http = TestBed.inject(HttpTestingController);
    dialogue = jasmine.createSpyObj<HTMLDialogElement>('dialogue', ['showModal', 'close']);
    fixture.detectChanges();
    http.expectOne(url).flush([2025, 2024]);
  });

  afterEach(() => http.verify());

  it('supprime seulement l’archive choisie après confirmation et actualise la liste', () => {
    const actualiser = spyOn(component.bilanModifie, 'emit');
    component.ouvrirSuppression(2025, dialogue);
    expect(dialogue.showModal).toHaveBeenCalled();
    http.expectOne(url + '/2025/suppression').flush(apercu);
    expect(component.annulerDonnees).toBeFalse();
    component.confirmerSuppression(dialogue);
    const req = http.expectOne(r => r.url === url + '/2025' && r.method === 'DELETE');
    expect(req.request.params.get('annulerDonnees')).toBe('false');
    expect(req.request.params.get('revision')).toBe('revision-1');
    req.flush(null, { status: 204, statusText: 'No Content' });
    expect(component.annees).toEqual([2024]);
    expect(dialogue.close).toHaveBeenCalled();
    expect(actualiser).toHaveBeenCalled();
  });

  it('interdit la restauration d’un import ancien ou conflictuel', () => {
    component.ouvrirSuppression(2025, dialogue);
    http.expectOne(url + '/2025/suppression').flush({...apercu, journalDisponible: false});
    component.annulerDonnees = true;
    component.confirmerSuppression(dialogue);
    http.expectNone(r => r.method === 'DELETE');
    component.ouvrirSuppression(2025, dialogue);
    http.expectOne(url + '/2025/suppression').flush({
      ...apercu, champs: [{ modification: {source: 'EAU', avant: 12, apres: 40},
        actuelle: 50, conflit: true, motif: 'Valeur modifiée' }]
    });
    component.annulerDonnees = true;
    component.confirmerSuppression(dialogue);
    http.expectNone(r => r.method === 'DELETE');
  });

  it('préserve la liste et invalide l’aperçu lorsque le backend détecte un conflit', () => {
    component.ouvrirSuppression(2025, dialogue);
    http.expectOne(url + '/2025/suppression').flush(apercu);
    component.annulerDonnees = true;
    component.confirmerSuppression(dialogue);
    const req = http.expectOne(r => r.url === url + '/2025' && r.method === 'DELETE');
    expect(req.request.params.get('annulerDonnees')).toBe('true');
    req.flush('Valeur modifiée', {status: 409, statusText: 'Conflict'});
    expect(component.annees).toEqual([2025, 2024]);
    expect(component.suppression).toBeUndefined();
    expect(component.erreurSuppression).toContain('Valeur modifiée');
    expect(dialogue.close).not.toHaveBeenCalled();
  });
  it('exige le choix, le motif et la confirmation avant la réconciliation', () => {
    const proposition = { annee: 2025, revision: 'rev-1', source: 'ARCHIVE', active: null, journal: [],
      proposition: { totalSecteurs: 3384.48, totalScopes: 2669.48, ecart: 715, mobiliteInternationale: 715,
        eligible: true, message: '', hypotheses: [{ id: 'h1', type: 'OMISSION_OU_ECART_PARTIEL', affectations: [{ secteur: 'Déplacements internationaux', poste: 'DEPLACEMENTS_PROFESSIONNELS', libelle: 'Déplacements professionnels', scope: 3, avant: 497.18, apres: 1212.18, delta: 715, justification: '' }], totalApres: 3384.48, ecartRestant: 0, variation: 715 }], diagnostics: [], limiteAtteinte: false } };
    component.ouvrirReconciliation(2025, dialogue);
    const endpoint = url + '/2025/reconciliation-scopes';
    http.expectOne(endpoint).flush(proposition);
    component.hypotheseScope = 'h1';
    component.motifScope = 'Contrôle validé';
    component.confirmerReconciliation(false,dialogue);
    http.expectNone(r => r.method === 'POST');
    component.absenceDoubleComptage = true;
    component.confirmerReconciliation(false,dialogue);
    const req = http.expectOne(r => r.url === endpoint && r.method === 'POST');
    expect(req.request.body).toEqual({revision:'rev-1',hypotheseId:'h1',
      motif:'Contrôle validé',confirmerAbsenceDoubleComptage:true,annuler:false,refuser:false});
    req.flush({...proposition,revision:'rev-2',active:{action:'VALIDER',poste:'DEPLACEMENTS_PROFESSIONNELS'}});
    expect(component.reconciliation?.revision).toBe('rev-2');
  });
  it('répartit à la main un écart de scopes sur plusieurs onglets, partiellement, et envoie les lignes', () => {
    const r: any = { annee: 2024, revision: 'rev-1', source: 'RECALCUL', journal: [], active: null, saisieManuellePossible: true,
      secteursManuels: [{ secteur: 'Energie', postes: [{ poste: 'COMBUSTION', libelle: 'Combustion', scope: 1 }, { poste: 'ELECTRICITE', libelle: 'Électricité', scope: 2 }] },
        { secteur: 'Achats', postes: [{ poste: 'ACHATS', libelle: 'Achats', scope: 3 }] }],
      proposition: { totalSecteurs: 1020, totalScopes: 1000, ecart: 20, eligible: false, message: 'Écart inexpliqué', hypotheses: [], diagnostics: [], limiteAtteinte: false } };
    component.ouvrirReconciliation(2024, dialogue);
    const endpoint = url + '/2024/reconciliation-scopes';
    http.expectOne(endpoint).flush(r);
    component.ajouterLigneManuelle(); component.ajouterLigneManuelle();
    const [a, b] = component.lignesManuelles;
    component.changerSecteurManuel(a, 'Energie'); a.montant = 12.5;
    expect(a.poste).toBe('COMBUSTION');
    a.poste = 'ELECTRICITE';
    component.changerSecteurManuel(b, 'Achats'); b.montant = 30;
    expect(component.repartitionValide).withContext('écart agrandi (reste -22,5)').toBeFalse();
    b.montant = 4;
    expect(component.repartitionValide).toBeTrue();
    expect(component.resteManuel).toBeCloseTo(3.5, 6);
    component.motifScope = 'Oublis retrouvés';
    component.confirmerReconciliation(false, dialogue);
    http.expectNone(r2 => r2.method === 'POST');
    component.absenceDoubleComptage = true;
    component.confirmerReconciliation(false, dialogue);
    const req = http.expectOne(x => x.url === endpoint && x.method === 'POST');
    expect(req.request.body).toEqual({ revision: 'rev-1', hypotheseId: null, motif: 'Oublis retrouvés', confirmerAbsenceDoubleComptage: true,
      annuler: false, refuser: false, lignes: [{ secteur: 'Energie', poste: 'ELECTRICITE', montant: 12.5 }, { secteur: 'Achats', poste: 'ACHATS', montant: 4 }] });
    req.flush('La somme saisie dépasse l’écart.', { status: 422, statusText: 'Unprocessable' });
    expect(component.reconciliation).withContext('la saisie reste à corriger').toBeDefined();
    expect(component.lignesManuelles.length).toBe(2);
  });
  it('modifie une répartition active : lignes reprises, corrigées, puis remplacement en une seule décision', () => {
    const active = { action: 'VALIDER', poste: null, montant: 25, posteAvant: null, posteApres: null, totalAvant: 1000, totalApres: 1025,
      motif: 'm', auteur: 'a', date: 'd', hypotheseId: 'MANUELLE-1', affectations: [
        { secteur: 'Energie', poste: 'ACHATS', libelle: 'Achats', scope: 3, avant: 50, apres: 59, delta: 9, justification: '' },
        { secteur: 'Autres déplacements France', poste: 'ELECTRICITE', libelle: 'Électricité', scope: 2, avant: 100, apres: 116, delta: 16, justification: '' }] };
    const r: any = { annee: 2024, revision: 'rev-1', source: 'RECONCILIE', journal: [active], active, saisieManuellePossible: true,
      secteursManuels: [{ secteur: 'Energie', postes: [{ poste: 'COMBUSTION', libelle: 'Combustion', scope: 1 }, { poste: 'ACHATS', libelle: 'Achats', scope: 3 }] },
        { secteur: 'Autres déplacements France', postes: [{ poste: 'DEPLACEMENTS_PROFESSIONNELS', libelle: 'Dépl.', scope: 3 }, { poste: 'ELECTRICITE', libelle: 'Élec.', scope: 2 }] },
        { secteur: 'Autres immobilisations', postes: [{ poste: 'IMMOBILISATIONS', libelle: 'Immobilisations', scope: 3 }] }],
      proposition: { totalSecteurs: 1020, totalScopes: 1000, ecart: 20, eligible: false, message: '', hypotheses: [], diagnostics: [], limiteAtteinte: false } };
    component.ouvrirReconciliation(2024, dialogue);
    const endpoint = url + '/2024/reconciliation-scopes';
    http.expectOne(endpoint).flush(r);
    component.modifierRepartition();
    expect(component.modeRemplacement).toBeTrue();
    expect(component.lignesManuelles).toEqual([{ montant: 9, secteur: 'Energie', poste: 'ACHATS' },
      { montant: 16, secteur: 'Autres déplacements France', poste: 'ELECTRICITE' }]);
    component.changerSecteurManuel(component.lignesManuelles[1], 'Autres immobilisations');
    expect(component.lignesManuelles[1].poste).toBe('IMMOBILISATIONS');
    component.motifScope = 'Mauvais poste corrigé'; component.absenceDoubleComptage = true;
    component.confirmerReconciliation(false, dialogue);
    const req = http.expectOne(x => x.url === endpoint && x.method === 'POST');
    expect(req.request.body.remplacer).toBeTrue();
    expect(req.request.body.lignes).toEqual([{ secteur: 'Energie', poste: 'ACHATS', montant: 9 }, { secteur: 'Autres immobilisations', poste: 'IMMOBILISATIONS', montant: 16 }]);
    req.flush({ ...r, revision: 'rev-2' });
    expect(component.modeRemplacement).toBeFalse();
    expect(component.lignesManuelles.length).toBe(0);
  });
  it('recharge la liste quand le tableau de bord change d’établissement et ignore une réponse périmée', () => {
    component.entiteId = 3;
    component.ngOnChanges({ entiteId: new SimpleChange(2, 3, false) });
    const ancienne = http.expectOne(ApiEndpoints.historiques(3));
    component.entiteId = 4;
    component.ngOnChanges({ entiteId: new SimpleChange(3, 4, false) });
    http.expectOne(ApiEndpoints.historiques(4)).flush([2024]);
    ancienne.flush([2019, 2020]);
    expect(component.annees).toEqual([2024]);
  });
  it('prévient le tableau de bord quand le super admin choisit un autre établissement dans le panneau', () => {
    const suivi = spyOn(component.entiteIdChange, 'emit');
    component.choisirEntite(5);
    http.expectOne(ApiEndpoints.historiques(5)).flush([]);
    expect(suivi).toHaveBeenCalledWith(5);
    expect(component.annees).toEqual([]);
  });
  it('bloque le recalcul incomplet et valide uniquement les facteurs explicitement sélectionnés', () => {
    const c = {annee:2025,revision:'r1',source:'ARCHIVE',archive:{bilanCarboneTotalGlobal:100,avertissementsCalcul:[]},
      recalcul:{bilanCarboneTotalGlobal:10,avertissementsCalcul:['Manquant']},
      rapport:{secteurs:[],anomaliesExcel:[],donneesNonTransferees:[],blocages:['Écart'],activationPossible:false},
      facteurs:[{id:'f1',demande:{annee:2025,categorie:'Verre',type:'Recyclage',unite:'produit'},facteur:{annee:2025,categorie:'Verre',type:'Recyclage',unite:'produit',valeur:639,source:'DECHETS!D7'},constat:''}],facteursValides:[]};
    component.ouvrirRecalcul(2025,dialogue);
    http.expectOne(url+'/2025/recalcul').flush(c);
    component.changerSource('RECALCUL',dialogue);
    http.expectNone(r=>r.method==='PUT');
    component.selectionFacteur('f1',true);component.motifFacteurs='Contrôle';
    component.validerFacteurs();http.expectNone(r=>r.method==='POST');
    component.confirmerValeursFacteurs=true;component.validerFacteurs();
    const req=http.expectOne(url+'/2025/facteurs-recalcul');
    expect(req.request.body).toEqual({revision:'r1',ids:['f1'],motif:'Contrôle',confirmer:true});
    req.flush({...c,revision:'r2',facteurs:[]});
    expect(component.comparaison?.revision).toBe('r2');
  });
  it('ne transfère un groupe qu’après confirmation et envoie l’empreinte actualisée', () => {
    const c = {annee:2025,revision:'r1',source:'ARCHIVE',archive:{bilanCarboneTotalGlobal:100,avertissementsCalcul:[]},
      recalcul:{bilanCarboneTotalGlobal:10,avertissementsCalcul:[]},
      rapport:{secteurs:[],anomaliesExcel:[],donneesNonTransferees:[],blocages:[],activationPossible:false},facteurs:[],facteursValides:[]};
    component.ouvrirRecalcul(2025,dialogue);
    http.expectOne(url+'/2025/recalcul').flush(c);
    component.ouvrirComplement();
    http.expectOne(url+'/2025/complement/apercu').flush({revision:'r1',empreinte:'e1',groupes:[{id:'ENERGIE:reseau_ville',champs:[]}],lignes:[],nomsManquants:[],avertissements:[]});
    component.groupesComplement.add('ENERGIE:reseau_ville');component.motifComplement='Vérifié';
    component.confirmerComplement();http.expectNone(url+'/2025/complement/confirmer');
    component.confirmationComplement=true;component.confirmerComplement();
    const req=http.expectOne(url+'/2025/complement/confirmer');
    expect(req.request.body.empreinte).toBe('e1');
    expect(req.request.body.groupes).toEqual(['ENERGIE:reseau_ville']);
    req.flush({...c,revision:'r2'});expect(component.comparaison?.revision).toBe('r2');
  });
  it('valide une source mixte avec choix explicites et empreinte des montants', () => {
    const c = {annee:2025,revision:'r1',source:'ARCHIVE',archive:{bilanCarboneTotalGlobal:100,avertissementsCalcul:[]},
      recalcul:{bilanCarboneTotalGlobal:10,avertissementsCalcul:[]},
      rapport:{secteurs:[],anomaliesExcel:[],donneesNonTransferees:[],blocages:[],activationPossible:false},facteurs:[],facteursValides:[],
      choixSecteurs:[{id:'ENERGIE',secteur:'Énergie',historique:10,recalcule:12,eligible:true,constat:''},
        {id:'INTERNATIONAL',secteur:'International',historique:90,recalcule:0,eligible:false,constat:''}],empreinteSecteurs:'h1'};
    component.ouvrirRecalcul(2025,dialogue);http.expectOne(url+'/2025/recalcul').flush(c);
    component.secteursChoisis.add('ENERGIE');expect(component.totalReconciliation).toBe(102);
    component.motifBilan='Vérifié';component.confirmerBilan();http.expectNone(url+'/2025/reconciliation-bilan');
    component.confirmationBilan=true;component.confirmerBilan();
    const req=http.expectOne(url+'/2025/reconciliation-bilan');
    expect(req.request.body).toEqual({revision:'r1',empreinte:'h1',secteurs:['ENERGIE'],motif:'Vérifié',confirmer:true});
    req.flush({...c,revision:'r2',source:'RECONCILIE'});expect(component.comparaison?.source).toBe('RECONCILIE');
  });
  it('autorise les ajouts manquants dans une liste numérique partielle sans écraser les présences', () => {
    component.complement={revision:'r1',empreinte:'e1',groupes:[],nomsManquants:[],avertissements:[],
      lignes:[{poste:'NUMERIQUE',source:'NUMERIQUE!B9',description:'Écran',listeOccupee:true,statut:'DEJA_PRESENT'},
        {poste:'NUMERIQUE',source:'NUMERIQUE!B20',description:'Télévision',listeOccupee:false,statut:'AJOUTER'},
        {poste:'ENTRETIENS',source:'BATIMENTS!A25',description:'ALG',listeOccupee:true,statut:'CONFLIT'}]};
    expect(component.listeBloquee('NUMERIQUE')).toBeFalse();
    expect(component.listeBloquee('ENTRETIENS')).toBeTrue();
    expect(component.statutLigne(component.complement.lignes[0])).toContain('Déjà présent');
  });
  it('garde les mêmes groupes de diagnostics entre deux rafraîchissements (sinon la liste se recrée en boucle)', () => {
    component.complement={revision:'r1',empreinte:'e1',groupes:[],nomsManquants:[],lignes:[],
      avertissements:['AUTO!B7 : erreur Excel #REF!','BATIMENTS!B45 : ligne conservée dans le classeur.','Information']};
    const groupes=component.diagnosticsComplement;
    expect(component.diagnosticsComplement).toBe(groupes);
    expect(groupes.map(g=>g.titre)).toEqual(['Erreurs Excel','Données à compléter ou non transférées','Informations et vérifications']);
    component.complement={...component.complement,avertissements:['Autre']};
    expect(component.diagnosticsComplement).not.toBe(groupes);
    expect(component.diagnosticsComplement[0].messages).toEqual(['Autre']);
  });
  it('distingue identités existantes, conflits et ajouts dans les véhicules et machines', () => {
    component.complement={revision:'r1',empreinte:'e1',groupes:[],nomsManquants:[],
      avertissements:['AUTO!B7 : erreur Excel #REF!','BATIMENTS!B45 : ligne conservée dans le classeur.'],
      lignes:[{poste:'AUTO',source:'AUTO!B7',description:'Zoé',listeOccupee:true,statut:'CONFLIT',motif:'Kilométrage différent',
        differences:[{champ:'nombre_kilometres_par_voiture_moyen',actuelle:1000,proposee:1500}]},
        {poste:'AUTO',source:'AUTO!B8',description:'Prius',listeOccupee:false,statut:'AJOUTER'},
        {poste:'FUGITIVES',source:'EMISSIONS FUGITIVES!B7',description:'Machine',listeOccupee:true,statut:'DEJA_PRESENT'}]};
    expect(component.listeBloquee('AUTO')).toBeFalse();
    expect(component.listeBloquee('FUGITIVES')).toBeTrue();
    expect(component.statutLigne(component.complement.lignes[0])).toBe('Kilométrage différent');
    expect(component.diagnosticsComplement.length).toBe(2);
    expect(component.valeurComparaison(false)).toBe('Non');
  });
  it('propose les effectifs à zéro et respecte les choix avant la comparaison', () => {
    component.fichier = new File(['test'], 'test.xlsx');
    component.analyser();
    http.expectOne(url+'/apercu').flush({
      bilan:{annee:2024, erreurs:[], secteurs:{}}, empreinte:'abc', facteursVerifies:[{}],
      champs:[
        {cle:'SALARIES', actuelle:0, proposee:900, conflit:true},
        {cle:'ETUDIANTS', actuelle:350, proposee:11000, conflit:true}
      ]
    });
    expect([...component.remplacements]).toEqual(['SALARIES']);
    component.remplacements.clear();
    component.prioriteClasseur=false;
    component.confirmer();
    const req=http.expectOne(url+'/confirmer');
    expect(req.request.body.has('remplacer')).toBeFalse();
    expect(req.request.body.has('prioriteClasseur')).toBeFalse();
    req.flush({annee:2024});
    http.expectOne(url+'/2024/recalcul').flush({rapport:{activationPossible:true}});
    http.expectOne(url).flush([2024]); // liste relue après l'import
    expect(component.message).toContain('enregistré');
  });
  it('envoie une seule confirmation pour les quantités simples et les facteurs contrôlés', () => {
    component.fichier = new File(['test'], 'test.xlsx');
    component.analyser();
    http.expectOne(url+'/apercu').flush({
      bilan:{annee:2024, erreurs:[], secteurs:{}}, empreinte:'abc', facteursVerifies:[{}],
      champs:[
        {cle:'MOBILITE DOM-TRAV!C9', unite:'km', actuelle:0, proposee:200, conflit:true},
        {cle:'ACHATS!D13', unite:'€', actuelle:0, proposee:300, conflit:true},
        {cle:'ACHATS!D14', unite:'€', actuelle:150, proposee:300, conflit:true},
        {cle:'ACHATS!B5', unite:'ramettes', actuelle:0, proposee:300, conflit:true}
      ]
    });
    component.confirmer();
    const req=http.expectOne(url+'/confirmer');
    expect(req.request.body.getAll('remplacer')).toEqual(['MOBILITE DOM-TRAV!C9','ACHATS!D13']);
    expect(req.request.body.get('prioriteClasseur')).toBe('true');
    req.flush({annee:2024});
    http.expectOne(url+'/2024/recalcul').flush({}, {status:500,statusText:'Erreur'});
    http.expectOne(url).flush([2024]); // liste relue après l'import
    expect(component.message).toContain('enregistré');
  });
  it('envoie les facteurs lus dans le classeur et résume la reprise en trois catégories', () => {
    component.fichier = new File(['test'], 'test.xlsx');
    component.analyser();
    http.expectOne(url+'/apercu').flush({
      bilan:{annee:2024, erreurs:[], avertissements:['BATIMENTS!B45 : date conventionnelle'], secteurs:{}}, empreinte:'abc',
      facteursVerifies:[], facteursClasseur:[{}, {}, {}],
      champs:[{cle:'EAU', actuelle:null, proposee:10, conflit:false}, {cle:'ACHATS!D14', unite:'€', actuelle:150, proposee:300, conflit:true}],
      lignes:[{poste:'BATIMENTS', source:'BATIMENTS!A8', description:'A', listeOccupee:false},
              {poste:'BATIMENTS', source:'BATIMENTS!A9', description:'B', listeOccupee:true}]
    });
    expect(component.synthese).toEqual({pretes: 1 + 1 + 3, aVerifier: 1 + 1, aCompleter: 1});
    component.prioriteClasseur = false;
    expect(component.synthese?.pretes).toBe(2);
    component.prioriteClasseur = true;
    component.confirmer();
    const req = http.expectOne(url+'/confirmer');
    expect(req.request.body.get('prioriteClasseur')).toBe('true');
    req.flush({annee:2024});
    http.expectOne(url+'/2024/recalcul').flush({rapport:{activationPossible:false}});
    http.expectOne(url).flush([2024]); // liste relue après l'import
  });
  it('présélectionne les groupes vides signalés par le back, sans toucher aux saisies existantes', () => {
    component.fichier = new File(['test'], 'test.xlsx');
    component.analyser();
    http.expectOne(url+'/apercu').flush({
      bilan:{annee:2024, erreurs:[], avertissements:[], secteurs:{}}, empreinte:'abc',
      reprisesSures:['DECHETS:om:Q', 'DECHETS:om:T', 'ENERGIE:reseau_ville:Q'],
      champs:[
        {cle:'DECHETS:om:Q', unite:'t', actuelle:0, proposee:60, conflit:true},
        {cle:'DECHETS:om:T', unite:'code métier', actuelle:0, proposee:1, conflit:true},
        {cle:'ENERGIE:reseau_ville:Q', unite:'MWh PCS', actuelle:0, proposee:3600, conflit:true},
        {cle:'AUTRE MOB FR!E9', unite:'km', actuelle:4000, proposee:5000, conflit:true}
      ], lignes:[]
    });
    expect([...component.remplacements].sort()).toEqual(['DECHETS:om:Q', 'DECHETS:om:T', 'ENERGIE:reseau_ville:Q']);
  });
  it('affiche les erreurs bloquantes à côté du bouton de confirmation désactivé', () => {
    component.fichier = new File(['test'], 'test.xlsx');
    component.analyser();
    http.expectOne(url+'/apercu').flush({
      bilan:{annee:2024, erreurs:['Feuille manquante : DECHETS'], avertissements:[], secteurs:{}},
      empreinte:'abc', etablissement:'Test', champs:[], lignes:[]
    });
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    const bloc = el.querySelector('.blocages');
    expect(bloc?.textContent).toContain('Feuille manquante : DECHETS');
    expect((el.querySelector('.confirm-row button') as HTMLButtonElement).disabled).toBeTrue();
  });
  it('fait vérifier la lecture d’un classeur recalé et renvoie les correspondances choisies', () => {
    const bilan = {annee:2024, erreurs:[], avertissements:[], secteurs:{}, correspondancesAVerifier:true,
      correspondances:[{onglet:'ENERGIE', source:'ENERGIE', statut:'REALIGNE', lignesDeplacees:9, colonnesDeplacees:0, aVerifier:true,
        ecarts:[{type:'NON_REPRIS', attendu:null, trouve:'Électricité hors chauffage', adresse:'ENERGIE!D14', valeurs:'1200'},
                {type:'ABSENT', attendu:'Consommation Electricité spécifique', trouve:null, adresse:'A12'}]}]};
    component.fichier = new File(['test'], 'test.xlsx');
    component.analyser();
    http.expectOne(url+'/apercu').flush({bilan, empreinte:'e1', etablissement:'Test', champs:[], lignes:[]});
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('.lecture')?.textContent).toContain('Électricité hors chauffage');
    const bouton = () => el.querySelector('.confirm-row button') as HTMLButtonElement;
    expect(bouton().disabled).toBeTrue();

    const o = component.ongletsLecture[0];
    component.associer(o, o.ecarts[0], 'A12');
    component.relancerAvecCorrespondances();
    const relance = http.expectOne(url+'/apercu');
    expect(JSON.parse((relance.request.body as FormData).get('correspondances') as string))
      .toEqual([{onglet:'ENERGIE', adresse:'A12', libelle:'Électricité hors chauffage'}]);
    relance.flush({bilan:{...bilan, correspondances:[{...bilan.correspondances[0], ecarts:[]}]}, empreinte:'e2', etablissement:'Test', champs:[], lignes:[]});
    fixture.detectChanges();
    component.lectureVerifiee = true;
    fixture.detectChanges();
    expect(bouton().disabled).toBeFalse();
    component.confirmer();
    const confirmation = http.expectOne(url+'/confirmer');
    const corps = confirmation.request.body as FormData;
    expect(corps.get('correspondancesVerifiees')).toBe('true');
    expect(corps.get('empreinte')).toBe('e2');
    expect(corps.get('correspondances')).toContain('Électricité hors chauffage');
    confirmation.flush({annee:2024});
    http.match(() => true).forEach(r => r.flush({rapport:{activationPossible:true}}));
  });
});
