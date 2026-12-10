package tcucl.back_tcucl.historique;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ImportPatrimoineTest {
    private LecteurBilan.Bilan bilan(String feuille,Map<String,Object> valeurs) {
        var cellules=valeurs.entrySet().stream().map(e->new LecteurBilan.Cellule(e.getKey(),e.getValue(),false)).toList();
        return new LecteurBilan.Bilan(2025,0,0,"Test",Map.of(),BigDecimal.ZERO,
            List.of(new LecteurBilan.Poste(feuille,cellules)),List.of(),new ArrayList<>(),new ArrayList<>());
    }
    private Map<String,Object> voyages() {
        var v=new HashMap<String,Object>(Map.of("C6","PROS","E6","STAGES ETUDIANTS","G6","SEMESTRES ETUDIANTS",
            "C7","Avion","D7","Train","E7","Avion","F7","Train","G7","Avion","H7","Train"));
        return v;
    }
    @Test void refuserPaysDupliqueTrainIncompatibleEtNombreFractionnaire(){
        var v=voyages();
        v.put("B9","Allemagne");v.put("C9",BigDecimal.ONE);
        v.put("B10","Allemagne");v.put("D10",BigDecimal.ONE);
        v.put("B11","Japon");v.put("D11",BigDecimal.ONE);
        v.put("B12","Belgique");v.put("C12",new BigDecimal("1.5"));
        v.put("B13","Italie");v.put("G13",BigDecimal.TEN);
        var b=bilan("MOB INTERNATIO",v);
        var lignes=ImportPatrimoine.lire(b.postes().get(0),v,b);
        assertEquals(1,lignes.size());
        assertTrue(lignes.get(0).description().contains("Italie"));
        assertTrue(b.avertissements().stream().anyMatch(s->s.contains("pays en double")));
        assertTrue(b.avertissements().stream().anyMatch(s->s.contains("train non pris en charge")));
    }
    @Test void nePasDevinerUnPourcentageDeFuiteSansFormatExcel(){
        var v=new HashMap<String,Object>();
        v.put("B6","Description machine");v.put("C6","Type de fluide");v.put("E6","Quantité fluides (en kg)");
        v.put("F6","Taux de fuite connu ?");v.put("G6","Taux de fuite réel");v.put("H6","Type de machine");
        v.put("B7","Climatisation");v.put("C7","R134a");v.put("E7",BigDecimal.TEN);v.put("F7","Oui");v.put("G7",new BigDecimal("0.2"));
        var b=bilan("EMISSIONS FUGITIVES",v);
        assertTrue(ImportPatrimoine.lire(b.postes().get(0),v,b).isEmpty());
        assertTrue(b.avertissements().stream().anyMatch(x->x.contains("pourcentage")));
    }
    @Test void refuserDeuxMethodesDeRestaurationEtDeuxTraficSimultanes(){
        var b=bilan("ACHATS",Map.of("B41",BigDecimal.ONE,"B45",BigDecimal.TEN));
        var champs=new ArrayList<ChampsHistoriques.Champ>();
        ImportScalairesComplexes.comparer(null,0,b,false,champs);
        assertTrue(champs.isEmpty());
        assertTrue(b.avertissements().stream().anyMatch(x->x.contains("plusieurs méthodes")));
        var n=bilan("NUMERIQUE",Map.of("B38",BigDecimal.ONE,"B39",BigDecimal.TEN));
        ImportScalairesComplexes.comparer(null,0,n,false,champs);
        assertTrue(champs.isEmpty());
        assertTrue(n.avertissements().stream().anyMatch(x->x.contains("trafic ambigu")));
    }
}
