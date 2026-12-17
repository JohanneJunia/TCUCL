package tcucl.back_tcucl.historique;

import java.io.IOException;
import java.security.*;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/historiques/{entiteId}")
@PreAuthorize("hasRole('ROLE_SUPERADMIN') or hasRole('ROLE_ADMIN_' + #entiteId)")
public class ImportHistoriqueController {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final LecteurBilan lecteur = new LecteurBilan();

    private final tcucl.back_tcucl.repository.AnneeRepository anneeRepository;
    private final tcucl.back_tcucl.repository.EntiteRepository entiteRepository;
    private final tcucl.back_tcucl.service.impl.SyntheseEGESServiceImpl saisie;

    // Constructeur pour les tests JDBC d'archives anciennes, sans contexte JPA.
    ImportHistoriqueController(JdbcTemplate db, ObjectMapper json) {
        this(db,json,null,null,null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ImportHistoriqueController(JdbcTemplate db, ObjectMapper json,
            tcucl.back_tcucl.repository.AnneeRepository anneeRepository,
            tcucl.back_tcucl.repository.EntiteRepository entiteRepository,
            tcucl.back_tcucl.service.impl.SyntheseEGESServiceImpl saisie) {
        this.db=db;
        this.json=json;
        this.anneeRepository=anneeRepository;
        this.entiteRepository=entiteRepository;
        this.saisie=saisie;
    }

    public record Apercu(long entiteId,String etablissement,String empreinte,boolean existe,boolean anneeACreer,List<ChampsHistoriques.Champ> champs,List<ImportListesHistoriques.Proposition> lignes,LecteurBilan.Bilan bilan,ReconciliationScopes.Proposition propositionScopes, List<FacteursRecalculHistorique.Facteur> facteursVerifies,
            List<FacteursRecalculHistorique.Facteur> facteursClasseur, List<String> reprisesSures) {}

    /**
     * Conflits dont tout le groupe (quantité, unité, traitement…) est vide ou nul dans les formulaires :
     * rien n'a été saisi pour l'année, le classeur peut remplir sans écraser de saisie. Présélectionnés
     * à l'aperçu, toujours décochables (un zéro peut être volontaire).
     */
    static List<String> reprisesSures(List<ChampsHistoriques.Champ> champs) {
        var parGroupe = new LinkedHashMap<String, List<ChampsHistoriques.Champ>>();
        for (var c : champs) parGroupe.computeIfAbsent(ChampsHistoriques.groupe(c.cle()), k -> new ArrayList<>()).add(c);
        var sures = new ArrayList<String>();
        for (var groupe : parGroupe.values())
            if (groupe.stream().allMatch(c -> c.actuelle() == null || c.actuelle().signum() == 0)
                    && groupe.stream().anyMatch(c -> c.proposee() != null && c.proposee().signum() != 0))
                groupe.stream().filter(ChampsHistoriques.Champ::isConflit).forEach(c -> sures.add(c.cle()));
        return List.copyOf(sures);
    }

    private boolean existe(long entiteId,int annee) {
        return Boolean.TRUE.equals(db.queryForObject("""
            select exists(select 1 from bilan_historique where entite_id=? and annee=?)
            """,Boolean.class,entiteId,annee));
    }
    private static String empreinte(byte[] bytes) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private record CleFacteur(String categorie,String type,String unite) {
        static CleFacteur de(String c,String t,String u) {
            return new CleFacteur(LecteurBilan.cle(Objects.toString(c,"")),LecteurBilan.cle(Objects.toString(t,"")),
                LecteurBilan.cle(Objects.toString(u,"")));
        }
    }
    private void comparerFacteurs(LecteurBilan.Bilan bilan) {
        var valeurs=new HashMap<CleFacteur,Double>();
        db.query("select categorie,type,unite,facteur_emission from facteurs_emission where annee_validite=?",
            (org.springframework.jdbc.core.RowCallbackHandler) r -> {
                if(r.getObject(4)!=null)
                    valeurs.put(CleFacteur.de(r.getString(1),r.getString(2),r.getString(3)),r.getDouble(4));
            },bilan.annee());
        if(valeurs.isEmpty()) {
            bilan.avertissements().add("Aucun référentiel de facteurs enregistré pour "+bilan.annee()+".");
            return;
        }
        var introuvables=new ArrayList<String>();
        for(var f:bilan.facteurs()) {
            Double ref=valeurs.get(CleFacteur.de(f.categorie(),f.type(),f.unite()));
            String position="FACTEURS EMISSION!"+f.adresse()+" ("+f.type()+", "+f.unite()+")";
            if(ref==null) introuvables.add(position);
            else if(Math.abs(ref-f.valeur().doubleValue())>Math.max(1e-8,Math.abs(ref)*1e-6))
                bilan.avertissements().add(position+" : classeur "+f.valeur()+", référentiel "+ref+".");
        }
        if(!introuvables.isEmpty())
            bilan.avertissements().add(introuvables.size()+" facteur(s) du classeur sans correspondance annuelle exacte (ex. "
                +String.join(" ; ",introuvables.subList(0,Math.min(3,introuvables.size())))+").");
    }

    @PostMapping("/apercu")
    public ResponseEntity<?> apercu(@PathVariable long entiteId,@RequestParam MultipartFile file,
            @RequestParam(required=false) String correspondances) throws Exception {
        return traiter(entiteId,file,null,Set.of(),null,correspondances,false,null);
    }

    // Compatibilité avec les appels directs des tests JDBC.
    public ResponseEntity<?> apercu(long entiteId,MultipartFile file) throws Exception {
        return apercu(entiteId,file,null);
    }

    @PostMapping("/confirmer")
    @Transactional(rollbackFor = Exception.class)
    public ResponseEntity<?> confirmerImport(@PathVariable long entiteId,@RequestParam MultipartFile file,
            @RequestParam String empreinte,@RequestParam(required=false) Set<String> remplacer,
            @RequestParam(defaultValue="false") boolean prioriteClasseur,
            @RequestParam(required=false) String correspondances,
            @RequestParam(defaultValue="false") boolean correspondancesVerifiees,Principal utilisateur) throws Exception {
        if(prioriteClasseur && utilisateur==null)return ResponseEntity.status(401).build();
        return traiter(entiteId,file,empreinte,remplacer==null?Set.of():remplacer,
            prioriteClasseur?utilisateur.getName():null,correspondances,correspondancesVerifiees,
            utilisateur==null?null:utilisateur.getName());
    }

    // Compatibilité avec les appels directs de la recette JDBC.
    @Transactional(rollbackFor = Exception.class)
    public ResponseEntity<?> confirmer(@PathVariable long entiteId,@RequestParam MultipartFile file,
                                       @RequestParam String empreinte, @RequestParam(required=false) Set<String> remplacer) throws Exception {
        return traiter(entiteId,file,empreinte,remplacer==null?Set.of():remplacer,null,null,false,null);
    }

    /** Correspondances validées par l'établissement (réutilisées à chaque lecture de ses classeurs). */
    @GetMapping("/correspondances")
    public List<AlignementModele.Libelle> correspondances(@PathVariable long entiteId) {
        return correspondancesEnregistrees(entiteId);
    }
    @DeleteMapping("/correspondances")
    @Transactional
    public ResponseEntity<Void> supprimerCorrespondance(@PathVariable long entiteId,@RequestParam String onglet,
            @RequestParam String adresse,@RequestParam String libelle) {
        int n=db.update("delete from correspondance_import where entite_id=? and onglet=? and adresse=? and libelle=?",
            entiteId,onglet,adresse,libelle);
        return n==0?ResponseEntity.notFound().build():ResponseEntity.noContent().build();
    }

    private List<AlignementModele.Libelle> correspondancesEnregistrees(long entiteId) {
        return db.query("select onglet,adresse,libelle from correspondance_import where entite_id=? order by onglet,adresse,libelle",
            (r,i)->new AlignementModele.Libelle(r.getString(1),r.getString(2),r.getString(3)),entiteId);
    }
    /** Correspondances proposées dans la requête : onglet du modèle, adresse d'une ligne du modèle, libellé du classeur. */
    private List<AlignementModele.Libelle> correspondancesDemandees(String brut) throws IOException {
        if(brut==null||brut.isBlank()) return List.of();
        var l=json.readValue(brut,new TypeReference<List<AlignementModele.Libelle>>(){});
        if(l.size()>100) throw new IllegalArgumentException("Trop de correspondances.");
        for(var c:l)
            if(c==null||!LecteurBilan.POSTES.contains(c.onglet())||c.adresse()==null||!c.adresse().matches("[A-Q][0-9]{1,4}")
                ||c.libelle()==null||c.libelle().isBlank()||c.libelle().length()>200)
                throw new IllegalArgumentException("Correspondance invalide.");
        return l.stream().map(c->new AlignementModele.Libelle(c.onglet(),c.adresse(),c.libelle().strip())).distinct().toList();
    }
    /** Lecture d'un classeur de l'établissement avec ses correspondances enregistrées. */
    private LecteurBilan.Bilan lire(long entiteId,byte[] classeur) throws IOException {
        return lecteur.lire(classeur,correspondancesEnregistrees(entiteId));
    }

    private ResponseEntity<?> traiter(long id,MultipartFile file,String confirmation,Set<String> remplacer,String auteurFacteurs,
                                      String correspondances,boolean correspondancesVerifiees,String auteur) throws Exception {
        if(file.isEmpty() || file.getSize()>10*1024*1024) return ResponseEntity.badRequest().body("Fichier vide ou supérieur à 10 Mio.");
        byte[] source=file.getBytes();
        String hash=empreinte(source);
        List<AlignementModele.Libelle> demandees;
        try { demandees=correspondancesDemandees(correspondances); }
        catch(IOException | IllegalArgumentException e) { return ResponseEntity.badRequest().body("Correspondances invalides."); }
        var utilisees=new ArrayList<>(correspondancesEnregistrees(id));
        demandees.stream().filter(c->!utilisees.contains(c)).forEach(utilisees::add);
        LecteurBilan.Bilan bilan;
        try { bilan=lecteur.lire(source,utilisees); }
        catch(IOException | RuntimeException e) { return ResponseEntity.badRequest().body("Classeur XLSX illisible."); }
        String recherche="select nom from entite where id=?";
        if(confirmation!=null) recherche+=" for update";
        List<String> noms=db.queryForList(recherche,String.class,id);
        if(noms.isEmpty()) return ResponseEntity.notFound().build();
        comparerFacteurs(bilan);
        var annees=db.queryForList("select id from annee where entite_id=? and annee_valeur=?"
            +(confirmation==null?"":" for update"),Long.class,id,bilan.annee());
        if(annees.size()>1) return ResponseEntity.status(409).body("Plusieurs années correspondent à cet établissement.");
        boolean creer=annees.isEmpty() && anneeRepository!=null;
        var champs=annees.isEmpty() && !creer ? List.<ChampsHistoriques.Champ>of():
            ChampsHistoriques.comparer(db,annees.isEmpty()?0:annees.get(0),bilan,confirmation!=null);
        var lignes=annees.isEmpty() && !creer ? List.<ImportListesHistoriques.Proposition>of():
                ImportListesHistoriques.comparer(db,annees.isEmpty()?0:annees.get(0),id,bilan,confirmation!=null);
        var verifies=FacteursRecalculHistorique.verifies(bilan);
        // Facteurs du classeur sans doublon contradictoire : utilisés pour ce bilan
        // uniquement quand le référentiel annuel n'a pas le facteur (jamais écrits dans le référentiel).
        var classeur=FacteursRecalculHistorique.sansAmbiguite(bilan).stream()
            .filter(f -> verifies.stream().noneMatch(v -> FacteursRecalculHistorique.memeCle(v,f))).toList();
        hash=empreinte(json.writeValueAsBytes(List.of(hash,id,annees,champs,lignes,verifies,classeur,utilisees)));
        if(confirmation!=null && !hash.equals(confirmation))
            return ResponseEntity.status(409).body("Le fichier ou les données en base ont changé. Relancez l’aperçu.");
        var resumeScopes=json.createObjectNode();
        resumeScopes.set("total",json.valueToTree(bilan.total()));
        resumeScopes.set("secteurs",json.valueToTree(bilan.secteurs()));
        var propositionScopes=ReconciliationScopes.proposer(resumeScopes,bilan.details());
        var apercu=new Apercu(id,noms.get(0),hash,existe(id,bilan.annee()),creer,champs,lignes,bilan,propositionScopes,verifies,classeur,reprisesSures(champs));
        if(confirmation==null) return ResponseEntity.ok(apercu);
        if(!bilan.erreurs().isEmpty()) return ResponseEntity.unprocessableEntity().body(apercu);
        if(apercu.existe()) return conflit();
        // Classeur recalé (onglets déplacés, renommés, libellés approchés) : lecture vérifiée par l'utilisateur.
        if(bilan.correspondancesAVerifier() && !correspondancesVerifiees)
            return ResponseEntity.unprocessableEntity().body("Vérifiez les correspondances de lecture du classeur avant de confirmer l’import.");
        int n=db.update("""
            insert into bilan_historique(entite_id,annee,historique,classeur)
            values(?,?,cast(? as jsonb),?) on conflict do nothing
            """,id,bilan.annee(),json.writeValueAsString(bilan),source);
        if (n == 1) {
            for(var c:demandees)
                db.update("""
                    insert into correspondance_import(entite_id,onglet,adresse,libelle,auteur) values(?,?,?,?,?)
                    on conflict do nothing
                    """,id,c.onglet(),c.adresse(),c.libelle(),auteur);
            if(auteurFacteurs!=null && (!verifies.isEmpty() || !classeur.isEmpty())) {
                String date=java.time.Instant.now().toString();
                var decisions=new ArrayList<FacteursRecalculHistorique.Decision>();
                verifies.forEach(f -> decisions.add(new FacteursRecalculHistorique.Decision(
                    f,auteurFacteurs,date,"Facteur du classeur contrôlé et retenu à l’import",true)));
                classeur.forEach(f -> decisions.add(new FacteursRecalculHistorique.Decision(
                    f,auteurFacteurs,date,"Facteur lu dans le classeur ("+f.source()+") : utilisé si le référentiel annuel n’a pas ce facteur",false)));
                db.update("update bilan_historique set facteurs_recalcul=cast(? as jsonb) where entite_id=? and annee=?",
                    json.writeValueAsString(decisions),id,bilan.annee());
            }
            List<JournalImportHistorique.Modification> journal;
            List<ImportListesHistoriques.Modification> journalLignes=List.of();
            if (creer) {
                var entite=entiteRepository.findById(id).orElseThrow();
                var annee=new tcucl.back_tcucl.entity.Annee(bilan.annee());
                entite.addAnnee(annee);
                long anneeId=anneeRepository.saveAndFlush(annee).getId();
                var nouveaux=ChampsHistoriques.comparer(db,anneeId,bilan,true);
                if (!bilan.erreurs().isEmpty()) throw new IllegalStateException("Initialisation incomplète des onglets.");
                // Les valeurs par défaut des nouveaux onglets ne sont pas des saisies préexistantes.
                journal=ChampsHistoriques.appliquer(db,anneeId,nouveaux,
                        nouveaux.stream().map(ChampsHistoriques.Champ::cle).collect(java.util.stream.Collectors.toSet()));
                journalLignes=ImportListesHistoriques.appliquer(db,anneeId,lignes);
            } else journal = annees.isEmpty() ? List.<JournalImportHistorique.Modification>of()
                    : ChampsHistoriques.appliquer(db, annees.get(0), champs, remplacer);
            if (!creer && !annees.isEmpty()) journalLignes=ImportListesHistoriques.appliquer(db,annees.get(0),lignes);
            db.update("update bilan_historique set journal_import=cast(? as jsonb),journal_lignes=cast(? as jsonb) where entite_id=? and annee=?",
                    json.writeValueAsString(journal),json.writeValueAsString(journalLignes), id, bilan.annee());
        }
        return n==1 ? ResponseEntity.status(201).body(Map.of("annee",bilan.annee())) : conflit();
    }
    private ResponseEntity<String> conflit() {
        return ResponseEntity.status(409).body("Un bilan existe déjà pour cet établissement et cette année. Import suspendu.");
    }
    public record ApercuSuppression(int annee, String etablissement, String revision,
                                     boolean journalDisponible, List<JournalImportHistorique.EtatChamp> champs,List<ImportListesHistoriques.EtatLigne> lignes) {}
    private record Archive(String revision, String journal,String lignes) {}

    private Optional<Archive> archive(long entiteId, int annee, boolean verrouiller) {
        return db.query("select revision::text,journal_import::text,journal_lignes::text from bilan_historique where entite_id=? and annee=?"
                + (verrouiller ? " for update" : ""), (rs, i) -> new Archive(rs.getString(1), rs.getString(2),rs.getString(3)),
                entiteId, annee).stream().findFirst();
    }

    private List<JournalImportHistorique.EtatChamp> examiner(long entiteId, int annee,
            Archive archive, boolean verrouiller) throws IOException {
        if (archive.journal() == null) return List.of();
        List<JournalImportHistorique.Modification> journal = json.readValue(archive.journal(),
                new TypeReference<List<JournalImportHistorique.Modification>>() {});
        if (journal.isEmpty()) return List.of();
        return JournalImportHistorique.examiner(db, entiteId, annee, journal, verrouiller);
    }

    private List<ImportListesHistoriques.EtatLigne> examinerLignes(long id,int annee,Archive archive,boolean lock) throws IOException {
        if(archive.lignes()==null)return List.of();
        return ImportListesHistoriques.examiner(db,id,annee,json.readValue(archive.lignes(),
                new TypeReference<List<ImportListesHistoriques.Modification>>() {}),lock);
    }

    @GetMapping("/{annee}/suppression")
    public ResponseEntity<ApercuSuppression> apercuSuppression(@PathVariable long entiteId,
            @PathVariable int annee) throws IOException {
        var archive = archive(entiteId, annee, false);
        if (archive.isEmpty()) return ResponseEntity.notFound().build();
        String nom = db.queryForObject("select nom from entite where id=?", String.class, entiteId);
        Archive a = archive.get();
        return ResponseEntity.ok(new ApercuSuppression(annee, nom, a.revision(), a.journal()!=null,
                examiner(entiteId, annee, a, false),examinerLignes(entiteId,annee,a,false)));
    }

    @DeleteMapping("/{annee}")
    @Transactional(rollbackFor = Exception.class)
    public ResponseEntity<?> supprimer(@PathVariable long entiteId, @PathVariable int annee,
            @RequestParam String revision, @RequestParam boolean annulerDonnees) throws IOException {
        // Même verrou d'établissement que l'import : sérialise import et suppression.
        if (db.queryForList("select id from entite where id=? for update", Long.class, entiteId).isEmpty())
            return ResponseEntity.notFound().build();
        var archive = archive(entiteId, annee, true);
        if (archive.isEmpty()) return ResponseEntity.notFound().build();
        Archive a = archive.get();
        if (!a.revision().equals(revision))
            return ResponseEntity.status(409).body("Le bilan a changé. Ouvrez de nouveau la confirmation.");
        if (annulerDonnees) {
            if (a.journal() == null)
                return ResponseEntity.status(409).body("Import ancien : les valeurs d'origine n'ont pas été enregistrées.");
            var etats = examiner(entiteId, annee, a, true);
            var etatsLignes=examinerLignes(entiteId,annee,a,true);
            if (etats.stream().anyMatch(JournalImportHistorique.EtatChamp::conflit)||etatsLignes.stream().anyMatch(ImportListesHistoriques.EtatLigne::conflit))
                return ResponseEntity.status(409).body("Des données métier ont changé depuis l'import. Aucune donnée supprimée ou restaurée.");
            JournalImportHistorique.restaurer(db, etats);
            ImportListesHistoriques.restaurer(db,etatsLignes);
        }
        if (db.update("delete from bilan_historique where entite_id=? and annee=? and revision=cast(? as uuid)",
                entiteId, annee, revision) != 1)
            throw new IllegalStateException("Suppression du bilan non effectuée.");
        return ResponseEntity.noContent().build();
    }

    public record ApercuReconciliation(int annee,String revision,String source,
            ReconciliationScopes.Proposition proposition,List<ReconciliationScopes.Decision> journal,
            ReconciliationScopes.Decision active,List<ReconciliationScopes.SecteurManuel> secteursManuels,
            boolean saisieManuellePossible) {}
    public record DemandeReconciliation(String revision,ReconciliationScopes.Poste poste,
            String motif,boolean confirmerAbsenceDoubleComptage,boolean annuler,String hypotheseId,boolean refuser,
            List<ReconciliationScopes.LigneManuelle> lignes,boolean remplacer) {
        public DemandeReconciliation(String revision,ReconciliationScopes.Poste poste,String motif,boolean confirmerAbsenceDoubleComptage,boolean annuler) {
            this(revision,poste,motif,confirmerAbsenceDoubleComptage,annuler,null,false,null,false);
        }
        public DemandeReconciliation(String revision,ReconciliationScopes.Poste poste,String motif,boolean confirmerAbsenceDoubleComptage,
                                     boolean annuler,String hypotheseId,boolean refuser) {
            this(revision,poste,motif,confirmerAbsenceDoubleComptage,annuler,hypotheseId,refuser,null,false);
        }
        public DemandeReconciliation(String revision,ReconciliationScopes.Poste poste,String motif,boolean confirmerAbsenceDoubleComptage,
                                     boolean annuler,String hypotheseId,boolean refuser,List<ReconciliationScopes.LigneManuelle> lignes) {
            this(revision,poste,motif,confirmerAbsenceDoubleComptage,annuler,hypotheseId,refuser,lignes,false);
        }
    }
    private record ArchiveReconciliation(String revision,String source,String historique,byte[] classeur,String journal) {}

    private Optional<ArchiveReconciliation> archiveReconciliation(long entiteId,int annee,boolean verrou) {
        return db.query("""
            select revision::text,source_synthese,(historique - 'postes' - 'avertissements')::text,
                   case when historique->'details' is null or historique->'details' = 'null'::jsonb
                       or historique->'details'->'valeurs'->>'versionAnalyseScopes' is null then classeur end,
                   reconciliations_scopes::text
            from bilan_historique where entite_id=? and annee=?
            """+(verrou?" for update":""),(rs,i)->new ArchiveReconciliation(
                rs.getString(1),rs.getString(2),rs.getString(3),rs.getBytes(4),rs.getString(5)),entiteId,annee).stream().findFirst();
    }

    private ApercuReconciliation construireReconciliation(int annee,ArchiveReconciliation a) throws IOException {
        var arbre = json.readTree(a.historique());
        var details = SyntheseAvecHistorique.lireDetails(json,arbre,a.classeur());
        var proposition = ReconciliationScopes.proposer(arbre,details);
        var journal = SyntheseAvecHistorique.lireJournal(json,a.journal());
        return new ApercuReconciliation(annee,a.revision(),a.source(),proposition,journal,ReconciliationScopes.active(journal),
            ReconciliationScopes.SECTEURS_MANUELS,ReconciliationScopes.saisieManuellePossible(proposition));
    }

    @GetMapping("/{annee}/reconciliation-scopes")
    public ResponseEntity<?> apercuReconciliation(@PathVariable long entiteId,@PathVariable int annee) throws IOException {
        var archive = archiveReconciliation(entiteId,annee,false);
        if (archive.isEmpty()) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(construireReconciliation(annee,archive.get()));
    }

    @PostMapping("/{annee}/reconciliation-scopes")
    @Transactional(rollbackFor=Exception.class)
    public ResponseEntity<?> confirmerReconciliation(@PathVariable long entiteId,@PathVariable int annee,
            @RequestBody DemandeReconciliation demande,org.springframework.security.core.Authentication utilisateur) throws IOException {
        if (utilisateur == null || !utilisateur.isAuthenticated())
            return ResponseEntity.status(403).build();
        if (demande == null || demande.motif() == null || demande.motif().isBlank() || demande.motif().length()>1000)
            return ResponseEntity.badRequest().body("Motif obligatoire (1000 caractères maximum).");
        if (db.queryForList("select id from entite where id=? for update",Long.class,entiteId).isEmpty())
            return ResponseEntity.notFound().build();
        var archive = archiveReconciliation(entiteId,annee,true);
        if (archive.isEmpty()) return ResponseEntity.notFound().build();
        var a = archive.get();
        if (!a.revision().equals(demande.revision()))
            return ResponseEntity.status(409).body("Le bilan a changé. Relancez l'aperçu.");
        var apercu = construireReconciliation(annee,a);
        String date = java.time.Instant.now().toString();
        ReconciliationScopes.Decision decision;
        ReconciliationScopes.Decision remplacee = null;
        if (demande.annuler() && demande.refuser()) return ResponseEntity.badRequest().body("Décisions incompatibles.");
        if (demande.remplacer() && (demande.annuler() || demande.refuser() || demande.lignes()==null || demande.lignes().isEmpty()))
            return ResponseEntity.badRequest().body("Seule une répartition manuelle peut remplacer la correction active.");
        if (demande.refuser()) {
            if (apercu.active() != null) return ResponseEntity.status(409).body("Annulez la correction active avant de refuser.");
            try {
                decision = ReconciliationScopes.refuser(apercu.proposition(),demande.hypotheseId(),demande.motif().strip(),utilisateur.getName(),date);
            } catch (IllegalArgumentException e) { return ResponseEntity.status(422).body(e.getMessage()); }
        } else if (demande.annuler()) {
            if (apercu.active() == null) return ResponseEntity.status(409).body("Aucune réconciliation active.");
            decision = ReconciliationScopes.annuler(apercu.active(),demande.motif().strip(),utilisateur.getName(),date);
        } else {
            if (apercu.active() != null && !demande.remplacer()) return ResponseEntity.status(409).body("Une réconciliation est déjà active. Annulez-la avant une nouvelle décision.");
            if (apercu.active() == null && demande.remplacer()) return ResponseEntity.status(409).body("Aucune réconciliation active à remplacer. Relancez l'aperçu.");
            if (!demande.confirmerAbsenceDoubleComptage()) return ResponseEntity.badRequest().body("Vérification de l'absence de double comptage obligatoire.");
            boolean manuelle = demande.lignes()!=null && !demande.lignes().isEmpty();
            if (manuelle && (demande.hypotheseId()!=null || demande.poste()!=null))
                return ResponseEntity.badRequest().body("Choisissez une hypothèse calculée ou une répartition manuelle, pas les deux.");
            try {
                decision = manuelle ?
                    ReconciliationScopes.activerManuelle(apercu.proposition(),
                        SyntheseAvecHistorique.lireDetails(json,json.readTree(a.historique()),a.classeur()),
                        demande.lignes(),demande.motif().strip(),utilisateur.getName(),date) :
                    demande.hypotheseId()!=null ?
                    ReconciliationScopes.activer(apercu.proposition(),demande.hypotheseId(),demande.motif().strip(),utilisateur.getName(),date) :
                    ReconciliationScopes.activer(apercu.proposition(),demande.poste(),demande.motif().strip(),utilisateur.getName(),date);
            } catch (IllegalArgumentException e) { return ResponseEntity.status(422).body(e.getMessage()); }
            // Modifier une répartition : l'ancienne correction est annulée puis la nouvelle validée, dans le même journal.
            if (demande.remplacer()) remplacee = ReconciliationScopes.annuler(apercu.active(),
                "Remplacée par une nouvelle répartition : "+demande.motif().strip(),utilisateur.getName(),date);
        }
        var decisions = remplacee == null ? List.of(decision) : List.of(remplacee,decision);
        // Uniquement le journal et la révision changent ; les totaux source et le fichier restent intacts.
        int n = db.update("""
            update bilan_historique
               set reconciliations_scopes = reconciliations_scopes || cast(? as jsonb), revision=gen_random_uuid()
             where entite_id=? and annee=? and revision::text=?
            """,json.writeValueAsString(decisions),entiteId,annee,a.revision());
        if (n != 1) return ResponseEntity.status(409).body("Le bilan a changé. Relancez l'aperçu.");
        return ResponseEntity.ok(construireReconciliation(annee,archiveReconciliation(entiteId,annee,false).orElseThrow()));
    }

    public record ComparaisonSynthese(int annee, String revision, String source,
            tcucl.back_tcucl.dto.SyntheseEGESResultatDto archive,
            tcucl.back_tcucl.dto.SyntheseEGESResultatDto recalcul,
            ControleRecalculHistorique.Rapport rapport,List<FacteursRecalculHistorique.Proposition> facteurs,
            List<FacteursRecalculHistorique.Decision> facteursValides,
            List<ReconciliationBilan.Choix> choixSecteurs,String empreinteSecteurs,ReconciliationBilan.Decision reconciliationBilan) {}
    private record ArchiveComparaison(String revision,String source,String historique,byte[] classeur,String journal,String facteurs,String reconciliation) {}
    private Optional<ArchiveComparaison> archiveComparaison(long id,int annee,boolean verrou) {
        return db.query("select revision::text,source_synthese,historique::text,classeur,reconciliations_scopes::text,facteurs_recalcul::text,reconciliation_bilan::text from bilan_historique where entite_id=? and annee=?"+(verrou?" for update":""),
            (rs,i)->new ArchiveComparaison(rs.getString(1),rs.getString(2),rs.getString(3),rs.getBytes(4),rs.getString(5),rs.getString(6),rs.getString(7)),id,annee).stream().findFirst();
    }
    private ComparaisonSynthese comparer(long id,int annee,ArchiveComparaison a) throws IOException {
        var calc=SyntheseAvecHistorique.recalculer(saisie,json,id,annee,a.facteurs());
        var original=SyntheseAvecHistorique.projeterArchive(json,a.historique(),a.classeur(),a.journal());
        LecteurBilan.Bilan bilan=null;
        try {bilan=lire(id,a.classeur());} catch(IOException|RuntimeException e) { /* diagnostic ci-dessous */ }
        var lecture=new ArrayList<String>();
        // Les avertissements de transfert d'un ancien import ne décrivent pas forcément
        // l'état actuel après un complément. Relire la source et comparer les valeurs présentes.
        if(bilan==null)json.readTree(a.historique()).path("avertissements").forEach(x->lecture.add(x.asText()));
        if(bilan!=null){
            var annees=db.queryForList("select id from annee where entite_id=? and annee_valeur=?",Long.class,id,annee);
            if(annees.size()==1) {
                // Comparer en lecture seule les champs transférables à leur valeur actuelle. Ne pas assimiler une modification volontaire à un échec d'import.
                for(var c:ChampsHistoriques.comparer(db,annees.get(0),bilan,false))
                    if(!JournalImportHistorique.identiques(c.actuelle(),c.proposee()))
                        lecture.add(c.source()+" : donnée non transférée ou modifiée depuis l'import (classeur : "+c.proposee()+", formulaire : "+c.actuelle()+").");
            }
            lecture.addAll(bilan.avertissements());
        }
        var rapport=ControleRecalculHistorique.comparer(original,calc,bilan,lecture);
        var propositions=bilan==null?List.<FacteursRecalculHistorique.Proposition>of():FacteursRecalculHistorique.proposer(bilan,calc.getFacteursManquants());
        var choix=ReconciliationBilan.proposer(original,calc);
        return new ComparaisonSynthese(annee,a.revision(),a.source(),original,calc,rapport,propositions,
            SyntheseAvecHistorique.lireFacteurs(json,a.facteurs()),choix,empreinteObjet(List.of(a.revision(),choix)),
            a.reconciliation()==null?null:json.readValue(a.reconciliation(),ReconciliationBilan.Decision.class));
    }

    @GetMapping("/{annee}/recalcul")
    public ResponseEntity<?> comparerSynthese(@PathVariable long entiteId,@PathVariable int annee) throws IOException {
        var a=archiveComparaison(entiteId,annee,false);
        if(a.isEmpty())return ResponseEntity.notFound().build();
        if(!anneeMetier(entiteId,annee))return ResponseEntity.status(409).body("Aucune année métier disponible pour le recalcul.");
        return ResponseEntity.ok(comparer(entiteId,annee,a.get()));
    }

    public record DemandeFacteurs(String revision,Set<String> ids,String motif,boolean confirmer) {}
    @PostMapping("/{annee}/facteurs-recalcul")
    @Transactional(rollbackFor=Exception.class)
    public ResponseEntity<?> confirmerFacteurs(@PathVariable long entiteId,@PathVariable int annee,
            @RequestBody DemandeFacteurs demande,org.springframework.security.core.Authentication utilisateur) throws IOException {
        if(utilisateur==null||!utilisateur.isAuthenticated())return ResponseEntity.status(403).build();
        if(demande==null||!demande.confirmer()||demande.ids()==null||demande.ids().isEmpty()||
           demande.motif()==null||demande.motif().isBlank()||demande.motif().length()>1000)
            return ResponseEntity.badRequest().body("Sélection, motif et confirmation obligatoires.");
        if(db.queryForList("select id from entite where id=? for update",Long.class,entiteId).isEmpty())return ResponseEntity.notFound().build();
        var archive=archiveComparaison(entiteId,annee,true);
        if(archive.isEmpty())return ResponseEntity.notFound().build();
        var a=archive.get();
        if(!a.revision().equals(demande.revision())||!anneeMetier(entiteId,annee))
            return ResponseEntity.status(409).body("Bilan modifié ou année métier indisponible. Relancez la comparaison.");
        var avant=comparer(entiteId,annee,a);
        var selection=avant.facteurs().stream().filter(p->demande.ids().contains(p.id())&&p.facteur()!=null).toList();
        if(selection.size()!=demande.ids().size())return ResponseEntity.status(422).body("Proposition introuvable, ambiguë ou devenue inutile.");
        var decisions=new ArrayList<>(avant.facteursValides());
        for(var p:selection) {
            if(decisions.stream().anyMatch(d->d.facteur().equals(p.facteur())))continue;
            decisions.add(new FacteursRecalculHistorique.Decision(p.facteur(),utilisateur.getName(),java.time.Instant.now().toString(),demande.motif().strip()));
        }
        if(db.update("update bilan_historique set facteurs_recalcul=cast(? as jsonb),revision=gen_random_uuid() where entite_id=? and annee=? and revision::text=?",
                json.writeValueAsString(decisions),entiteId,annee,a.revision())!=1)
            return ResponseEntity.status(409).body("Bilan modifié. Relancez la comparaison.");
        return ResponseEntity.ok(comparer(entiteId,annee,archiveComparaison(entiteId,annee,false).orElseThrow()));
    }
    private String empreinteObjet(Object objet) throws IOException {
        try {return empreinte(json.writeValueAsBytes(objet));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static boolean motifValide(String motif){return motif!=null&&!motif.isBlank()&&motif.length()<=1000;}
    public record DemandeBilanReconciliation(String revision,String empreinte,Set<String> secteurs,String motif,boolean confirmer) {}
    @PostMapping("/{annee}/reconciliation-bilan")
    @Transactional(rollbackFor=Exception.class)
    public ResponseEntity<?> confirmerBilanReconciliation(@PathVariable long entiteId,@PathVariable int annee,
            @RequestBody DemandeBilanReconciliation demande,org.springframework.security.core.Authentication utilisateur) throws IOException {
        if(utilisateur==null||!utilisateur.isAuthenticated())return ResponseEntity.status(403).build();
        if(demande==null||!demande.confirmer()||!motifValide(demande.motif()))return ResponseEntity.badRequest().body("Confirmez les montants et le motif.");
        if(db.queryForList("select id from entite where id=? for update",Long.class,entiteId).isEmpty())return ResponseEntity.notFound().build();
        var a=archiveComparaison(entiteId,annee,true).orElse(null);
        if(a==null)return ResponseEntity.notFound().build();
        if(!a.revision().equals(demande.revision())||!anneeMetier(entiteId,annee))return ResponseEntity.status(409).body("Bilan modifié.");
        var c=comparer(entiteId,annee,a);
        if(!c.empreinteSecteurs().equals(demande.empreinte()))return ResponseEntity.status(409).body("Les résultats ont changé. Relancez l'aperçu.");
        ReconciliationBilan.Decision d;
        try{d=ReconciliationBilan.valider(c.choixSecteurs(),demande.secteurs(),c.archive().getEffectifTotal(),
            utilisateur.getName(),java.time.Instant.now().toString(),demande.motif().strip());}
        catch(IllegalArgumentException e){return ResponseEntity.unprocessableEntity().body(e.getMessage());}
        if(db.update("""
            update bilan_historique set source_synthese='RECONCILIE',reconciliation_bilan=cast(? as jsonb),
              journal_complements=journal_complements || cast(? as jsonb),revision=gen_random_uuid()
            where entite_id=? and annee=? and revision::text=?
            """,json.writeValueAsString(d),json.writeValueAsString(List.of(Map.of("action","RECONCILIATION_SECTEURS","decision",d))),entiteId,annee,a.revision())!=1)
            throw new IllegalStateException("Bilan modifié.");
        return ResponseEntity.ok(comparer(entiteId,annee,archiveComparaison(entiteId,annee,false).orElseThrow()));
    }

    public record GroupeComplement(String id,List<ChampsHistoriques.Champ> champs) {}
    public record ApercuComplement(String revision,String empreinte,List<GroupeComplement> groupes,
            List<ImportListesHistoriques.Proposition> lignes,List<String> nomsManquants,List<String> avertissements) {}
    public record DemandeComplement(String revision,String empreinte,Set<String> groupes,Set<String> listes,
            Map<String,String> noms,String motif,boolean confirmer) {}
    private ApercuComplement completerApercu(long id,int annee,ArchiveComparaison a,Map<String,String> noms,boolean lock) throws IOException {
        var b=lire(id,a.classeur());
        b.avertissements().addAll(ImportPatrimoine.anomaliesTemporelles(b));
        var lignesAnnee=db.queryForList("select id from annee where entite_id=? and annee_valeur=?"+(lock?" for update":""),Long.class,id,annee);
        if(lignesAnnee.size()!=1)throw new IllegalArgumentException("Année métier absente ou ambiguë.");
        long anneeId=lignesAnnee.get(0);
        var manquants=new ArrayList<String>();
        for(var p:b.postes())if(p.nom().equals("BATIMENTS")){
            var cellules=new HashMap<String,Object>();p.cellules().forEach(c->cellules.put(c.adresse(),c.valeur()));
            // Un nom de patrimoine peut être précisé par l'utilisateur, sans modifier le classeur.
            // Aucun rapprochement inter-années automatique lorsque les noms sont ambigus.
            for(int r=8;r<=17;r++)if(cellules.get("A"+r) instanceof String nom&&!nom.isBlank()
                &&cellules.get("B"+r)!=null&&cellules.get("H"+r)!=null)
                manquants.add("BATIMENTS!A"+r);
            for(int r=45;r<=72;r++)if(cellules.get("B"+r) instanceof java.math.BigDecimal q&&q.signum()>0)
                manquants.add("BATIMENTS!DATE"+r);
            for(int r=25;r<=34;r++){
                Object nom=cellules.get("A"+r);
                if((nom==null||nom instanceof String t&&t.isBlank())&&cellules.get("B"+r)!=null&&cellules.get("G"+r)!=null)
                    manquants.add("BATIMENTS!A"+r);
            }
        }
        if(noms.size()>48||noms.entrySet().stream().anyMatch(e->!manquants.contains(e.getKey())||e.getValue()==null||e.getValue().isBlank()||e.getValue().length()>255))
            throw new IllegalArgumentException("Identité de patrimoine invalide ou cellule non modifiable.");
        var tous=ChampsHistoriques.comparer(db,anneeId,b,lock);
        ComplementVoyages.comparer(db,anneeId,b,lock,tous);
        var groupes=new ArrayList<GroupeComplement>();
        var parGroupe=new LinkedHashMap<String,List<ChampsHistoriques.Champ>>();
        for(var c:tous)parGroupe.computeIfAbsent(ChampsHistoriques.groupe(c.cle()),k->new ArrayList<>()).add(c);
        parGroupe.forEach((k,v)->{if(v.stream().anyMatch(c->!JournalImportHistorique.identiques(c.actuelle(),c.proposee())))groupes.add(new GroupeComplement(k,v));});
        // Réutiliser uniquement une date attestée par le journal d'une insertion historique,
        // si la ligne correspondante est encore intégralement inchangée. Sinon redemander la date.
        var nomsEffectifs=new HashMap<>(noms);
        var datesJournal=new HashMap<String,String>();
        var archive=archive(id,annee,lock).orElseThrow();
        if(archive.lignes()!=null){
            var mobiliers=json.readValue(archive.lignes(),new TypeReference<List<ImportListesHistoriques.Modification>>(){}).stream()
                .filter(l->l.poste().equals("MOBILIER")&&l.source().matches("BATIMENTS!B[0-9]+")).toList();
            for(var etat:ImportListesHistoriques.examiner(db,id,annee,mobiliers,lock)){
                if(etat.conflit())continue;
                var l=etat.modification();
                var cle=l.source().replace("!B","!DATE");
                var date=json.readTree(l.contenu()).path("date_ajout").asText("");
                if(manquants.contains(cle)&&!noms.containsKey(cle)&&!date.isBlank())datesJournal.put(cle,date);
            }
        }
        nomsEffectifs.putAll(datesJournal);
        var lignes=ImportListesHistoriques.comparer(db,anneeId,id,b,lock,nomsEffectifs);
        // Une date récupérée ne doit jamais servir à créer une nouvelle ligne.
        if(lignes.stream().anyMatch(l->l.poste().equals("MOBILIER")&&datesJournal.containsKey(l.source().replace("!B","!DATE"))&&!l.statut().equals("DEJA_PRESENT"))){
            datesJournal.clear();
            lignes=ImportListesHistoriques.comparer(db,anneeId,id,b,lock,noms);
        }
        var presentes=lignes.stream().filter(l->"DEJA_PRESENT".equals(l.statut())).map(ImportListesHistoriques.Proposition::source).collect(java.util.stream.Collectors.toSet());
        manquants.removeIf(source->!noms.containsKey(source)&&(presentes.contains(source)||datesJournal.containsKey(source)&&presentes.contains(source.replace("!DATE","!B"))));
        if(!b.erreurs().isEmpty())throw new IllegalArgumentException("Classeur ou onglet invalide : "+String.join("; ",b.erreurs()));
        return new ApercuComplement(a.revision(),empreinteObjet(List.of(a.revision(),anneeId,groupes,lignes,new TreeMap<>(noms))),
            groupes,lignes,manquants,List.copyOf(b.avertissements()));
    }
    @PostMapping("/{annee}/complement/apercu")
    public ResponseEntity<?> apercuComplement(@PathVariable long entiteId,@PathVariable int annee,
            @RequestBody Map<String,String> noms) throws IOException {
        var a=archiveComparaison(entiteId,annee,false).orElse(null);
        if(a==null)return ResponseEntity.notFound().build();
        try{return ResponseEntity.ok(completerApercu(entiteId,annee,a,noms==null?Map.of():noms,false));}
        catch(IllegalArgumentException e){return ResponseEntity.unprocessableEntity().body(e.getMessage());}
    }
    @PostMapping("/{annee}/complement/confirmer")
    @Transactional(rollbackFor=Exception.class)
    public ResponseEntity<?> confirmerComplement(@PathVariable long entiteId,@PathVariable int annee,
            @RequestBody DemandeComplement d,org.springframework.security.core.Authentication utilisateur) throws IOException {
        if(utilisateur==null||!utilisateur.isAuthenticated())return ResponseEntity.status(403).build();
        if(d==null||!d.confirmer()||!motifValide(d.motif())||d.groupes()==null||d.listes()==null||
            d.groupes().isEmpty()&&d.listes().isEmpty())return ResponseEntity.badRequest().body("Sélection, confirmation et motif obligatoires.");
        if(db.queryForList("select id from entite where id=? for update",Long.class,entiteId).isEmpty())return ResponseEntity.notFound().build();
        var a=archiveComparaison(entiteId,annee,true).orElse(null);
        if(a==null)return ResponseEntity.notFound().build();
        if(!a.revision().equals(d.revision()))return ResponseEntity.status(409).body("Bilan modifié.");
        ApercuComplement apercu;
        var noms=d.noms()==null?Map.<String,String>of():d.noms();
        try{apercu=completerApercu(entiteId,annee,a,noms,true);}
        catch(IllegalArgumentException e){return ResponseEntity.unprocessableEntity().body(e.getMessage());}
        if(!apercu.empreinte().equals(d.empreinte()))return ResponseEntity.status(409).body("Les données métier ont changé. Relancez l'aperçu.");
        var groupes=apercu.groupes().stream().filter(g->d.groupes().contains(g.id())).toList();
        if(groupes.size()!=d.groupes().size())return ResponseEntity.unprocessableEntity().body("Champ inconnu.");
        var selection=apercu.lignes().stream().filter(l->d.listes().contains(l.poste())).toList();
        // Seules les nouvelles identités validées peuvent être transférées ; aucun conflit de liste n'est écrasé.
        var lignes=selection.stream().filter(l->!l.listeOccupee()||!ImportListesHistoriques.rapprochement(l.poste())).toList();
        if(!lignes.stream().map(ImportListesHistoriques.Proposition::poste).collect(java.util.stream.Collectors.toSet()).equals(d.listes())
            ||lignes.stream().anyMatch(ImportListesHistoriques.Proposition::listeOccupee))
            return ResponseEntity.unprocessableEntity().body("Liste sans ajout sûr, occupée ou doublon : rapprochement manuel nécessaire.");
        long anneeId=db.queryForObject("select id from annee where entite_id=? and annee_valeur=?",Long.class,entiteId,annee);
        var champs=groupes.stream().flatMap(g->g.champs().stream()).toList();
        // Pour les lignes initialement importées, actualiser le journal uniquement si la ligne
        // entière était encore identique à l'état journalisé avant cette écriture.
        var ancienAvant=archive(entiteId,annee,true).orElseThrow();
        var journalMaj=new HashSet<Long>();
        if(champs.stream().anyMatch(c->ComplementVoyages.cible(c.cle())!=null)&&ancienAvant.lignes()!=null){
            var jl=json.readValue(ancienAvant.lignes(),new TypeReference<List<ImportListesHistoriques.Modification>>(){});
            for(var l:jl)if(l.poste().equals("VOYAGES")){
                var actuel=db.queryForList("select to_jsonb(t)::text from voyage_mob_internationale t where id=? for update",String.class,l.id());
                if(actuel.size()==1&&actuel.get(0).equals(l.contenu()))journalMaj.add(l.id());
            }
        }
        var modifications=ChampsHistoriques.appliquer(db,anneeId,champs,champs.stream().map(ChampsHistoriques.Champ::cle).collect(java.util.stream.Collectors.toSet()));
        var ajouts=ImportListesHistoriques.appliquer(db,anneeId,lignes,true);
        var ancien=archive(entiteId,annee,true).orElseThrow();
        // Garder la première valeur avant import, et la dernière valeur réellement écrite.
        String journal=null;
        if(ancien.journal()!=null){
            var precedents=json.readValue(ancien.journal(),new TypeReference<List<JournalImportHistorique.Modification>>(){});
            var m=new LinkedHashMap<String,JournalImportHistorique.Modification>();
            precedents.forEach(x->m.put(x.cle(),x));
            for(var x:modifications){
                var precedent=m.get(x.cle());
                // Une saisie intervenue entre deux imports ne doit pas disparaître lors de l'annulation.
                boolean continu=precedent!=null&&precedent.ligneId()==x.ligneId()&&precedent.anneeId()==x.anneeId()
                    && JournalImportHistorique.identiques(precedent.apres(),x.avant());
                m.put(x.cle(),continu?new JournalImportHistorique.Modification(x.anneeId(),x.ligneId(),x.cle(),x.source(),precedent.avant(),x.apres()):x);
            }
            journal=json.writeValueAsString(m.values());
        }
        var journalLignes=new ArrayList<ImportListesHistoriques.Modification>();
        if(ancien.lignes()!=null)journalLignes.addAll(json.readValue(ancien.lignes(),new TypeReference<List<ImportListesHistoriques.Modification>>(){}));
        for(int i=0;i<journalLignes.size();i++){
            var l=journalLignes.get(i);
            if(l.poste().equals("VOYAGES")&&journalMaj.contains(l.id())&&modifications.stream().anyMatch(m->m.ligneId()==l.id()&&ComplementVoyages.cible(m.cle())!=null)){
                String contenu=db.queryForObject("select to_jsonb(t)::text from voyage_mob_internationale t where id=?",String.class,l.id());
                journalLignes.set(i,new ImportListesHistoriques.Modification(l.poste(),l.source(),l.anneeId(),l.parentId(),l.id(),contenu));
            }
        }
        journalLignes.addAll(ajouts);
        var trace=Map.of("action","COMPLEMENT","auteur",utilisateur.getName(),"date",java.time.Instant.now().toString(),"motif",d.motif().strip(),
            "champs",modifications,"lignes",ajouts,"noms",noms);
        if(db.update("""
            update bilan_historique set journal_import=cast(? as jsonb),journal_lignes=cast(? as jsonb),
             journal_complements=journal_complements || cast(? as jsonb),source_synthese='ARCHIVE',revision=gen_random_uuid()
            where entite_id=? and annee=? and revision::text=?
            """,journal,json.writeValueAsString(journalLignes),json.writeValueAsString(List.of(trace)),entiteId,annee,a.revision())!=1)
            throw new IllegalStateException("Bilan modifié.");
        return ResponseEntity.ok(comparer(entiteId,annee,archiveComparaison(entiteId,annee,false).orElseThrow()));
    }

    private boolean anneeMetier(long id,int annee) {
        return Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from annee where entite_id=? and annee_valeur=?)",Boolean.class,id,annee));
    }

    @PutMapping("/{annee}/source-synthese")
    @Transactional
    public ResponseEntity<?> sourceSynthese(@PathVariable long entiteId,@PathVariable int annee,
            @RequestParam String revision,@RequestParam String source) throws IOException {
        if(!Set.of("ARCHIVE","RECALCUL").contains(source)) return ResponseEntity.badRequest().body("Source inconnue.");
        if(db.queryForList("select id from entite where id=? for update",Long.class,entiteId).isEmpty())
            return ResponseEntity.notFound().build();
        if(source.equals("RECALCUL")) {
            var a=archiveComparaison(entiteId,annee,true);
            if(a.isEmpty())return ResponseEntity.notFound().build();
            if(!a.get().revision().equals(revision)||!anneeMetier(entiteId,annee))
                return ResponseEntity.status(409).body("Bilan modifié ou année métier indisponible.");
            if(!comparer(entiteId,annee,a.get()).rapport().activationPossible())
                return ResponseEntity.status(409).body("Recalcul incomplet ou écarts non résolus : la source historique est conservée.");
        }
        int n=db.update("update bilan_historique set source_synthese=?,revision=gen_random_uuid() where entite_id=? and annee=? and revision::text=?",
                source,entiteId,annee,revision);
        return n==1?ResponseEntity.noContent().build():ResponseEntity.status(409).body("Le bilan a changé. Relancez la comparaison.");
    }

    @GetMapping
    public List<Integer> annees(@PathVariable long entiteId) {
        return db.queryForList("select annee from bilan_historique where entite_id=? order by annee desc",Integer.class,entiteId);
    }
    @GetMapping(value="/{annee}",produces=MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> consulter(@PathVariable long entiteId,@PathVariable int annee) {
        return ResponseEntity.of(db.queryForList("select historique::text from bilan_historique where entite_id=? and annee=?",
            String.class,entiteId,annee).stream().findFirst());
    }
    @GetMapping("/{annee}/source")
    public ResponseEntity<byte[]> source(@PathVariable long entiteId,@PathVariable int annee) {
        var fichiers=db.queryForList("select classeur from bilan_historique where entite_id=? and annee=?",byte[].class,entiteId,annee);
        if(fichiers.isEmpty()) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().header("Content-Disposition","attachment; filename=bilan-"+annee+".xlsx")
            .contentType(MediaType.APPLICATION_OCTET_STREAM).body(fichiers.get(0));
    }
}
