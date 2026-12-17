package tcucl.back_tcucl.historique;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DiagnosticEcartsHistoriqueTest {
    private static BigDecimal n(String v){return new BigDecimal(v);}
    private static LecteurBilan.Poste poste(String nom,Map<String,Object> m){
        return new LecteurBilan.Poste(nom,m.entrySet().stream().map(e->new LecteurBilan.Cellule(e.getKey(),e.getValue(),false,e.getKey().equals("G7")?"0%":null)).toList());
    }
    private LecteurBilan.Bilan exemple(boolean ambigu,boolean mauvaiseUnite){
        var f=new LinkedHashMap<String,Object>(Map.of("B6","Description machine","C6","Type de fluide","D6","Facteur d'émission (kgCO2e/kg)",
          "E6","Quantité fluides (en kg)","F6","Taux de fuite connu ?","G6","Taux de fuite réel","I6","Taux de fuite théorique","J6","Fuite (en kg)","K6","Emissions GES (TCO2e)"));
        f.putAll(Map.of("B7","Machine A","C7","R410a","D7",n("1924"),"E7",n("17"),"F7","Oui","G7",n(".2"),"I7",n(".09"),"J7",n("4.93"),"K7",n("9.48532")));
        f.putAll(Map.of("B8","Machine B","C8","HFC – 227ea","E8",n("10"),"F8","Non","I8",n(".1"),"J8",n("1"),"K8",n("0")));
        var ref=new HashMap<String,Object>(Map.of("A19","EMISSIONS FUGITIVES","A20","R410a","B20",n("1924"),"C20",mauvaiseUnite?"kgCO2e/l":"kgCO2e/kg de fuite fluide","A21","HFC – 227ea","B21",n("2640"),"A23","Armoire","B23",n(".06"),"C23","Taux de fuite %/an"));
        if(ambigu){ref.put("A22","HFC – 227ea");ref.put("B22",n("2000"));}
        var a=Map.<String,Object>of("F4","Emissions GES (TCO2e/an)","G4","Incertitude","H4","Incertitude","A20","TOTAL - POSTE ACHATS","D20",n("662.40"),"F5",n("474.95"),"G5",n("3.95"),"H5",n("183.50"));
        return new LecteurBilan.Bilan(2024,0,0,"test",Map.of(),BigDecimal.ZERO,List.of(poste("EMISSIONS FUGITIVES",f),poste("FACTEURS EMISSION",ref),poste("ACHATS",a)),List.of(),new ArrayList<>(),new ArrayList<>());
    }
    @Test void anomaliesCompensatoiresEtIncertitude(){
        var anomalies=new ArrayList<String>();
        var c=DiagnosticEcartsHistorique.analyser(exemple(false,false),anomalies);
        assertEquals(3,c.size(),anomalies.toString());
        var f=c.stream().filter(x->x.secteur().equals("Emissions fugitives")).map(DiagnosticEcartsHistorique.Contribution::variation).reduce(BigDecimal.ZERO,BigDecimal::add);
        assertEquals(0,n("-.30372").compareTo(f));
        assertEquals(0,n("-187.45").compareTo(c.get(2).variation()));
        var bilan=DiagnosticEcartsHistorique.bilan(c,List.of(new ControleRecalculHistorique.Ecart("Emissions fugitives",31.806f,31.502f,-.304,""),new ControleRecalculHistorique.Ecart("Achats",866.795f,679.345f,-180d,"")));
        assertTrue(bilan.get(0).expliqueNumeriquement());
        assertFalse(bilan.get(1).expliqueNumeriquement());
    }
    @Test void facteurAmbiguOuUniteIncompatibleNeProduitPasDeCorrection(){
        for(var b:List.of(exemple(true,false),exemple(false,true))){
            var c=DiagnosticEcartsHistorique.analyser(b,new ArrayList<>());
            assertFalse(c.stream().anyMatch(x->x.source().endsWith("D8")));
        }
    }
    @Test void formatFrancaisSansNotationScientifique(){
        assertEquals("15\u202f000",FormatHistorique.nombre(n("1.5E+4")));
    }
    @Test void totalDechetsIncompletEtFuiteSansTauxReel(){
        var d=Map.<String,Object>of("F4","Emissions GES (TCO2e/an)","A5","Ordures ménagères","F5",n("10"),"F9",n("2.5"),"A11","Total - poste bâtiment","B11",n("10"));
        var f=new LinkedHashMap<String,Object>(Map.of("B6","Description machine","C6","Type de fluide","D6","Facteur d'émission (kgCO2e/kg)",
          "E6","Quantité fluides (en kg)","F6","Taux de fuite connu ?","G6","Taux de fuite réel","I6","Taux de fuite théorique","J6","Fuite (en kg)","K6","Emissions GES (TCO2e)"));
        f.putAll(Map.of("B7","groupe froid","C7","R404a","D7",n("3943"),"E7",n("1"),"F7","Oui","I7",n(".09"),"J7",n(".09"),"K7",n(".35487")));
        var b=new LecteurBilan.Bilan(2024,0,0,"test",Map.of(),BigDecimal.ZERO,List.of(poste("DECHETS",d),poste("EMISSIONS FUGITIVES",f)),List.of(),new ArrayList<>(),new ArrayList<>());
        var c=DiagnosticEcartsHistorique.analyser(b,new ArrayList<>());
        assertEquals(0,n("2.5").compareTo(c.stream().filter(x->x.secteur().equals("Déchets")).findFirst().orElseThrow().variation()));
        assertEquals(0,n("-.35487").compareTo(c.stream().filter(x->x.secteur().equals("Emissions fugitives")).findFirst().orElseThrow().variation()));
    }
    @Test void differencesDeMethodeDeLAncienModele(){
        var mi=Map.<String,Object>of("B12","Belgique","N12",n("2"),"B10","Allemagne","N10",n("5"));
        var num=Map.<String,Object>of("C47",n("81"));
        var b=new LecteurBilan.Bilan(2024,0,0,"test",Map.of(),BigDecimal.ZERO,List.of(poste("MOB INTERNATIO",mi),poste("NUMERIQUE",num)),List.of(),
            new ArrayList<>(List.of(AncienModeleV12.MARQUEUR+" : test")),new ArrayList<>());
        var c=DiagnosticEcartsHistorique.analyser(b,new ArrayList<>());
        assertEquals(0,n("-1.4").compareTo(c.stream().filter(x->x.secteur().equals("Déplacements internationaux")).findFirst().orElseThrow().variation()));
        assertEquals(0,n("19").compareTo(c.stream().filter(x->x.secteur().equals("Numérique")).findFirst().orElseThrow().variation()));
        var actuel=new LecteurBilan.Bilan(2024,0,0,"test",Map.of(),BigDecimal.ZERO,b.postes(),List.of(),new ArrayList<>(),new ArrayList<>());
        assertTrue(DiagnosticEcartsHistorique.analyser(actuel,new ArrayList<>()).isEmpty(),"modèle courant : aucune correction d'ancien modèle");
    }
}
