package tcucl.back_tcucl.historique;

import java.util.List;
import java.util.function.Consumer;
import tcucl.back_tcucl.service.impl.SyntheseEGESServiceImpl;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;
import tcucl.back_tcucl.service.SyntheseEGESService;

@Service
@Primary
public class SyntheseAvecHistorique implements SyntheseEGESService {
    private final SyntheseEGESServiceImpl saisie;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public SyntheseAvecHistorique(SyntheseEGESServiceImpl saisie,
                                  JdbcTemplate db, ObjectMapper json) {
        this.saisie=saisie;
        this.db=db;
        this.json=json;
    }
    static final String AVERTISSEMENT_RECALCUL = "Bilan historique recalculé à partir des formulaires : des données Excel peuvent ne pas avoir été transférées. Vérifiez les postes et les facteurs d’émission.";
    @Override
    public SyntheseEGESResultatDto getSyntheseEGESResultat(Long entiteId,Integer annee) {
        List<Archive> lignes=db.query("""
            select (historique - 'postes' - 'avertissements')::text,source_synthese,
                   case when historique->'details' is null or historique->'details' = 'null'::jsonb
                       or (reconciliations_scopes <> '[]'::jsonb and historique->'details'->'valeurs'->>'versionAnalyseScopes' is null)
                       then classeur end, reconciliations_scopes::text, facteurs_recalcul::text, reconciliation_bilan::text
            from bilan_historique where entite_id=? and annee=?
            """,(rs,i)->new Archive(rs.getString(1),rs.getString(2),rs.getBytes(3),rs.getString(4),rs.getString(5),rs.getString(6)),entiteId,annee);
        if(lignes.isEmpty()) return saisie.getSyntheseEGESResultat(entiteId,annee);
        if ("RECONCILIE".equals(lignes.get(0).source())) {
            var archive=lignes.get(0);
            SyntheseEGESResultatDto mixte;
            ReconciliationBilan.Decision decision;
            try{decision=json.readValue(archive.reconciliation(),ReconciliationBilan.Decision.class);mixte=ReconciliationBilan.projeter(decision);}
            catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException("Réconciliation illisible",e);}
            // Les scopes archivés restent une référence indépendante : jamais copiés dans les champs
            // actifs du bilan mixte, ni additionnés à ses secteurs ou utilisés en consolidation.
            try{
                var ref=projeterArchive(json,archive.historique(),archive.classeur(),archive.journal());
                mixte.setReferenceHistorique(ref);
                // Ventilation par scope des secteurs recalculés : celle du recalcul actuel des formulaires.
                java.util.Map<String,java.util.Map<String,Float>> ventilation=null;
                if(decision.secteurs().stream().anyMatch(ReconciliationBilan.Valeur::recalcule)) {
                    try { ventilation=recalculer(saisie,json,entiteId,annee,archive.facteurs()).getVentilationParSecteur(); }
                    catch(RuntimeException e) { ventilation=null; }
                }
                ReconciliationBilan.completerProjection(decision,mixte,ref,ventilation);
            }catch(RuntimeException|com.fasterxml.jackson.core.JsonProcessingException e){
                mixte.ajouterLimiteBilan("Référence par scope du classeur indisponible.");
            }
            return mixte;
        }
        if ("RECALCUL".equals(lignes.get(0).source())) {
            var resultat=recalculer(saisie,json,entiteId,annee,lignes.get(0).facteurs());
            try {
                var original=projeter(json.readTree(lignes.get(0).historique()));
                if(!resultat.isCalculComplet()||ControleRecalculHistorique.ecartsActifs(original,resultat))
                    resultat.ajouterAvertissementCalcul(AVERTISSEMENT_RECALCUL);
            } catch(com.fasterxml.jackson.core.JsonProcessingException e){resultat.ajouterAvertissementCalcul(AVERTISSEMENT_RECALCUL);}
            return resultat;
        }
        try { var archive = lignes.get(0); return projeterArchive(json,archive.historique(),archive.classeur(),archive.journal()); }
        catch(com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException("Synthèse historique illisible",e); }
    }
    @Override
    public tcucl.back_tcucl.dto.SyntheseConsolideeDto getSyntheseConsolidee(Integer annee) {
        return saisie.consolider(annee, this::getSyntheseEGESResultat);
    }

    private record Archive(String historique,String source,byte[] classeur,String journal,String facteurs,String reconciliation) {}

    static List<FacteursRecalculHistorique.Decision> lireFacteurs(ObjectMapper json,String journal) {
        try {return json.readValue(journal,new com.fasterxml.jackson.core.type.TypeReference<List<FacteursRecalculHistorique.Decision>>() {});}
        catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException("Journal des facteurs historiques illisible.",e);}
    }
    static SyntheseEGESResultatDto recalculer(SyntheseEGESServiceImpl saisie,ObjectMapper json,long entiteId,int annee,String journal) {
        try(var contexte=FacteursRecalculHistorique.ouvrir(annee,lireFacteurs(json,journal))){
            return saisie.getSyntheseEGESResultat(entiteId,annee);
        }
    }

    static SyntheseEGESResultatDto projeterArchive(ObjectMapper json,String historique,byte[] classeur)
            throws com.fasterxml.jackson.core.JsonProcessingException {
        return projeterArchive(json,historique,classeur,"[]");
    }

    static DetailsSyntheseHistorique lireDetails(ObjectMapper json,JsonNode arbre,byte[] classeur) throws java.io.IOException {
        var details=arbre.hasNonNull("details")?json.treeToValue(arbre.get("details"),DetailsSyntheseHistorique.class):null;
        if(classeur!=null && (details==null || !details.valeurs().containsKey(DetailsSyntheseHistorique.VERSION_ANALYSE)))
            return DetailsSyntheseHistorique.lire(classeur,arbre.required("total").decimalValue());
        return details;
    }
    static List<ReconciliationScopes.Decision> lireJournal(ObjectMapper json,String journal) throws com.fasterxml.jackson.core.JsonProcessingException {
        return json.readValue(journal,new com.fasterxml.jackson.core.type.TypeReference<List<ReconciliationScopes.Decision>>() {});
    }
    static SyntheseEGESResultatDto projeterArchive(ObjectMapper json,String historique,byte[] classeur,String journal)
            throws com.fasterxml.jackson.core.JsonProcessingException {
        JsonNode arbre = json.readTree(historique);
        var dto = projeter(arbre);
        try {
            DetailsSyntheseHistorique details = lireDetails(json,arbre,classeur);
            if (details == null) dto.ajouterAvertissementCalcul("Détails historiques indisponibles.");
            else {
                details.appliquer(dto);
                var decision = ReconciliationScopes.active(lireJournal(json,journal));
                if (decision != null) ReconciliationScopes.appliquer(dto,ReconciliationScopes.proposer(arbre,details),decision);
            }
        } catch (java.io.IOException | RuntimeException e) {
            dto.ajouterAvertissementCalcul("Les scopes et indicateurs du classeur historique n'ont pas pu être lus.");
        }
        return dto;
    }

    static SyntheseEGESResultatDto projeter(JsonNode historique) {
        int effectif=Math.addExact(historique.required("salaries").intValue(),historique.required("etudiants").intValue());
        var s=new SyntheseEGESResultatDto();
        s.setBilanHistorique(true);
        s.setEffectifTotal(effectif);
        JsonNode secteurs=historique.required("secteurs");
        poste(secteurs.required("Emissions fugitives"),effectif,s::setEmissionFugitivesGlobal,s::setEmissionFugitivesParUsager);
        poste(secteurs.required("Energie"),effectif,s::setEnergieGlobal,s::setEnergieParUsager);
        poste(secteurs.required("Déplacements domicile - travail"),effectif,s::setMobiliteDomicileTravailGlobal,s::setMobiliteDomicileTravailParUsager);
        poste(secteurs.required("Autres déplacements France"),effectif,s::setAutreMobiliteFrGlobal,s::setAutreMobiliteFrParUsager);
        poste(secteurs.required("Déplacements internationaux"),effectif,s::setMobiliteInternationalGlobal,s::setMobiliteInternationalParUsager);
        poste(secteurs.required("Bâtiments, mobilier et parkings"),effectif,s::setBatimentParkingGlobal,s::setBatimentParkingParUsager);
        poste(secteurs.required("Numérique"),effectif,s::setNumeriqueGlobal,s::setNumeriqueParUsager);
        poste(secteurs.required("Autres immobilisations"),effectif,s::setAutreImmobilisationGlobal,s::setAutreImmobilisationParUsager);
        poste(secteurs.required("Achats"),effectif,s::setAchatGlobal,s::setAchatParUsager);
        poste(secteurs.required("Déchets"),effectif,s::setDechetGlobal,s::setDechetParUsager);
        poste(historique.required("total"),effectif,s::setBilanCarboneTotalGlobal,s::setBilanCarboneTotalParUsager);
        return s;
    }
    private static void poste(JsonNode valeur,int effectif,Consumer<Float> global,Consumer<Float> relatif) {
        float tonnes=valeur.floatValue();
        global.accept(tonnes);
        if(effectif>0) relatif.accept(tonnes*1000/effectif);
    }
}
