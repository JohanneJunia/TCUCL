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
        List<String[]> lignes=db.query("""
            select (historique - 'postes' - 'avertissements')::text,source_synthese
            from bilan_historique where entite_id=? and annee=?
            """,(rs,i)->new String[]{rs.getString(1),rs.getString(2)},entiteId,annee);
        if(lignes.isEmpty()) return saisie.getSyntheseEGESResultat(entiteId,annee);
        if ("RECALCUL".equals(lignes.get(0)[1])) {
            var resultat=saisie.getSyntheseEGESResultat(entiteId,annee);
            resultat.ajouterAvertissementCalcul(AVERTISSEMENT_RECALCUL);
            return resultat;
        }
        try { return projeter(json.readTree(lignes.get(0)[0])); }
        catch(com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException("Synthèse historique illisible",e); }
    }
    @Override
    public tcucl.back_tcucl.dto.SyntheseConsolideeDto getSyntheseConsolidee(Integer annee) {
        return saisie.consolider(annee, this::getSyntheseEGESResultat);
    }

    static SyntheseEGESResultatDto projeter(JsonNode historique) {
        int effectif=Math.addExact(historique.required("salaries").intValue(),historique.required("etudiants").intValue());
        var s=new SyntheseEGESResultatDto();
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
