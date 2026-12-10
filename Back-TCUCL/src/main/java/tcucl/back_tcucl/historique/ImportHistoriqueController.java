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

    public record Apercu(long entiteId,String etablissement,String empreinte,boolean existe,boolean anneeACreer,List<ChampsHistoriques.Champ> champs,List<ImportListesHistoriques.Proposition> lignes,LecteurBilan.Bilan bilan) {}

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
        for(var f:bilan.facteurs()) {
            Double ref=valeurs.get(CleFacteur.de(f.categorie(),f.type(),f.unite()));
            String position="FACTEURS EMISSION!"+f.adresse()+" ("+f.type()+", "+f.unite()+")";
            if(ref==null) bilan.avertissements().add(position+" : correspondance annuelle introuvable.");
            else if(Math.abs(ref-f.valeur().doubleValue())>Math.max(1e-8,Math.abs(ref)*1e-6))
                bilan.avertissements().add(position+" : classeur "+f.valeur()+", référentiel "+ref+".");
        }
    }

    @PostMapping("/apercu")
    public ResponseEntity<?> apercu(@PathVariable long entiteId,@RequestParam MultipartFile file) throws Exception {
        return traiter(entiteId,file,null,Set.of());
    }

    @PostMapping("/confirmer")
    @Transactional(rollbackFor = Exception.class)
    public ResponseEntity<?> confirmer(@PathVariable long entiteId,@RequestParam MultipartFile file,
                                       @RequestParam String empreinte, @RequestParam(required=false) Set<String> remplacer) throws Exception {
        return traiter(entiteId,file,empreinte,remplacer==null?Set.of():remplacer);
    }

    private ResponseEntity<?> traiter(long id,MultipartFile file,String confirmation,Set<String> remplacer) throws Exception {
        if(file.isEmpty() || file.getSize()>10*1024*1024) return ResponseEntity.badRequest().body("Fichier vide ou supérieur à 10 Mio.");
        byte[] source=file.getBytes();
        String hash=empreinte(source);
        LecteurBilan.Bilan bilan;
        try { bilan=lecteur.lire(source); }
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
        hash=empreinte(json.writeValueAsBytes(List.of(hash,id,annees,champs,lignes)));
        if(confirmation!=null && !hash.equals(confirmation))
            return ResponseEntity.status(409).body("Le fichier ou les données en base ont changé. Relancez l’aperçu.");
        var apercu=new Apercu(id,noms.get(0),hash,existe(id,bilan.annee()),creer,champs,lignes,bilan);
        if(confirmation==null) return ResponseEntity.ok(apercu);
        if(!bilan.erreurs().isEmpty()) return ResponseEntity.unprocessableEntity().body(apercu);
        if(apercu.existe()) return conflit();
        int n=db.update("""
            insert into bilan_historique(entite_id,annee,historique,classeur)
            values(?,?,cast(? as jsonb),?) on conflict do nothing
            """,id,bilan.annee(),json.writeValueAsString(bilan),source);
        if (n == 1) {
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

    public record ComparaisonSynthese(int annee, String revision, String source,
            tcucl.back_tcucl.dto.SyntheseEGESResultatDto archive,
            tcucl.back_tcucl.dto.SyntheseEGESResultatDto recalcul) {}

    @GetMapping("/{annee}/recalcul")
    public ResponseEntity<?> comparerSynthese(@PathVariable long entiteId,@PathVariable int annee) throws IOException {
        var lignes=db.query("select revision::text,source_synthese,historique::text from bilan_historique where entite_id=? and annee=?",
                (rs,i)->new String[]{rs.getString(1),rs.getString(2),rs.getString(3)},entiteId,annee);
        if(lignes.isEmpty()) return ResponseEntity.notFound().build();
        var l=lignes.get(0);
        if (!anneeMetier(entiteId,annee)) return ResponseEntity.status(409).body("Aucune année métier disponible pour le recalcul.");
        var calc=saisie.getSyntheseEGESResultat(entiteId,annee);
        calc.ajouterAvertissementCalcul(SyntheseAvecHistorique.AVERTISSEMENT_RECALCUL);
        return ResponseEntity.ok(new ComparaisonSynthese(annee,l[0],l[1],SyntheseAvecHistorique.projeter(json.readTree(l[2])),calc));
    }
    private boolean anneeMetier(long id,int annee) {
        return Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from annee where entite_id=? and annee_valeur=?)",Boolean.class,id,annee));
    }

    @PutMapping("/{annee}/source-synthese")
    @Transactional
    public ResponseEntity<?> sourceSynthese(@PathVariable long entiteId,@PathVariable int annee,
            @RequestParam String revision,@RequestParam String source) {
        if(!Set.of("ARCHIVE","RECALCUL").contains(source)) return ResponseEntity.badRequest().body("Source inconnue.");
        if(db.queryForList("select id from entite where id=? for update",Long.class,entiteId).isEmpty())
            return ResponseEntity.notFound().build();
        if(source.equals("RECALCUL") && !anneeMetier(entiteId,annee))
            return ResponseEntity.status(409).body("Aucune année métier disponible.");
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
