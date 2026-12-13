package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto.FacteurManquant;
import static org.junit.jupiter.api.Assertions.*;

class FacteursRecalculHistoriqueTest {
    private static LecteurBilan.Bilan bilan(List<LecteurBilan.LigneFacteur> facteurs) {
        return new LecteurBilan.Bilan(2025,0,0,"Test",Map.of(),BigDecimal.ZERO,List.of(),facteurs,List.of(),List.of());
    }
    @Test void exactCompatibleEtPasDeFuiteEntreBilans(){
        var b=bilan(List.of(new LecteurBilan.LigneFacteur("B5","ENERGIE","Gaz","kgCO2e/kWh",new BigDecimal("0.23"))));
        var demande=new FacteurManquant(2025,"ENERGIE","Gaz","kgCO2e/kWh");
        var prop=FacteursRecalculHistorique.proposer(b,List.of(demande)).get(0);
        assertNotNull(prop.facteur());assertEquals("FACTEURS EMISSION!B5",prop.facteur().source());
        assertNull(FacteursRecalculHistorique.secours(2025,"ENERGIE","Gaz","kgCO2e/kWh"));
        try(var c=FacteursRecalculHistorique.ouvrir(2025,List.of(new FacteursRecalculHistorique.Decision(prop.facteur(),"admin","date","vérifié")))){
            assertNull(FacteursRecalculHistorique.prioritaire(2025,"ENERGIE","Gaz","kgCO2e/kWh"));
            assertEquals(0.23f,FacteursRecalculHistorique.secours(2025,"ENERGIE","Gaz","kgCO2e/kWh").getFacteurEmission());
            assertNull(FacteursRecalculHistorique.secours(2026,"ENERGIE","Gaz","kgCO2e/kWh"));
            assertNull(FacteursRecalculHistorique.secours(2025,"ENERGIE","Gaz","kgCO2e/MWh"));
            try(var autre=FacteursRecalculHistorique.ouvrir(2025,List.of())){assertNull(FacteursRecalculHistorique.secours(2025,"ENERGIE","Gaz",null));}
            assertNotNull(FacteursRecalculHistorique.secours(2025,"ENERGIE","Gaz",null));
        }
        assertNull(FacteursRecalculHistorique.secours(2025,"ENERGIE","Gaz",null));
    }
    @Test void valeursAmbiguesOuUnitesDifferentesRefusees(){
        var b=bilan(List.of(new LecteurBilan.LigneFacteur("B5","ENERGIE","Gaz","kgCO2e/kWh",BigDecimal.ONE),
            new LecteurBilan.LigneFacteur("B6","ENERGIE","Gaz","kgCO2e/MWh",BigDecimal.TEN)));
        assertNull(FacteursRecalculHistorique.proposer(b,List.of(new FacteurManquant(2025,"ENERGIE","Gaz",null))).get(0).facteur());
        assertNull(FacteursRecalculHistorique.proposer(b,List.of(new FacteurManquant(2025,"ENERGIE","Gaz","tCO2e/kWh"))).get(0).facteur());
        assertNull(FacteursRecalculHistorique.proposer(b,List.of(new FacteurManquant(2024,"ENERGIE","Gaz","kgCO2e/kWh"))).get(0).facteur());
    }
    @Test void facteurDechetDuClasseurExact() {
        var cellules=new ArrayList<LecteurBilan.Cellule>();
        Map.of("D4","Facteur d'émissions (kgCO2e/tonne)","E4","Emissions évitées (kgCO2e/tonnes)",
            "A6","Cartons","C6","Incinération","D6",new BigDecimal("120"),"E6",new BigDecimal("260"))
            .forEach((k,v)->cellules.add(new LecteurBilan.Cellule(k,v,false)));
        var b=new LecteurBilan.Bilan(2025,0,0,"Test",Map.of(),BigDecimal.ZERO,List.of(new LecteurBilan.Poste("DECHETS",cellules)),List.of(),List.of(),List.of());
        var manque=List.of(new FacteurManquant(2025,"Cartons","Incinération","produit"),
            new FacteurManquant(2025,"Cartons","Recyclage","produit"));
        var p=FacteursRecalculHistorique.proposer(b,manque);
        assertEquals(new BigDecimal("120"),p.get(0).facteur().valeur());assertNull(p.get(1).facteur());
    }
    @Test void unTotalEgalNeSuffitPasSansDetails(){
        var a=new SyntheseEGESResultatDto();var c=new SyntheseEGESResultatDto();
        a.setBilanCarboneTotalGlobal(10f);c.setBilanCarboneTotalGlobal(10f);
        var rapport=ControleRecalculHistorique.comparer(a,c,bilan(List.of()),List.of());
        assertFalse(rapport.activationPossible());assertEquals(10,rapport.secteurs().size());
    }
    @Test void reseauChaleurEtMobiliteFranceAvecUnitesControlees() {
        var energie=new ArrayList<LecteurBilan.Cellule>();
        Map.of("D6","En MWh PCS","G6","Facteur d'émission (kgCO2e/UF)","A10","Consommation de Réseau de chaleur urbain",
            "B10","Lille","D10",new BigDecimal("2802"),"G10",new BigDecimal("112"))
            .forEach((k,v)->energie.add(new LecteurBilan.Cellule(k,v,false)));
        var france=new ArrayList<LecteurBilan.Cellule>();
        Map.<String,Object>ofEntries(Map.entry("E8","Distance totale (A/R)"),Map.entry("G8","Distance totale (A/R)"),
            Map.entry("H8","Facteur d'émission"),Map.entry("K8","EGES total (TCO2e)"),Map.entry("A11","Avion"),Map.entry("C11","France"),
            Map.entry("G11",new BigDecimal("1920000")),Map.entry("H11",new BigDecimal("0.258")),
            Map.entry("I11",BigDecimal.ZERO),Map.entry("J11",new BigDecimal("495.36")))
            .forEach((k,v)->france.add(new LecteurBilan.Cellule(k,v,false)));
        var b=new LecteurBilan.Bilan(2025,0,0,"Test",Map.of(),BigDecimal.ZERO,
            List.of(new LecteurBilan.Poste("ENERGIE",energie),new LecteurBilan.Poste("AUTRE MOB FR",france)),List.of(),List.of(),List.of());
        var demandes=List.of(new FacteurManquant(2025,"ENERGIE","Réseau de chaleur Lille","kgCO2e/MWh PCS"),
            new FacteurManquant(2025,"MOBILITE LONGUE DISTANCE - Train en distance","Avion Frrance",null),
            new FacteurManquant(2025,"ENERGIE","Réseau de chaleur Lille","kgCO2e/kWh"));
        var p=FacteursRecalculHistorique.proposer(b,demandes);
        assertEquals(new BigDecimal("112"),p.get(0).facteur().valeur());
        assertEquals(new BigDecimal("0.258"),p.get(1).facteur().valeur());
        assertNull(p.get(2).facteur());
    }
    @Test void valeurNumeriqueDeReferenceSeulementSiCalculEtUniteCompatibles() {
        var cells=new ArrayList<LecteurBilan.Cellule>();
        Map.<String,Object>ofEntries(Map.entry("B8","Nombre"),Map.entry("C8","Durée d'amortissement"),
            Map.entry("D8","Emissions de GES précises connues?"),Map.entry("E8","Emissions réelles par produit (kgCO2e)"),
            Map.entry("F8","Facteur d'émissions (kgCO2e/produit)"),Map.entry("G8","Emissions GES (TCO2e/an)"),
            Map.entry("A20","Télévision - grande 55 pouces"),Map.entry("B20",BigDecimal.ONE),Map.entry("C20",new BigDecimal("3")),
            Map.entry("F20",new BigDecimal("500")),Map.entry("G20",new BigDecimal("0.166666666")),
            Map.entry("A28","Autre numérique en €"),Map.entry("B28",new BigDecimal("7500")),Map.entry("C28",new BigDecimal("3")),
            Map.entry("F28",new BigDecimal("0.917")),Map.entry("G28",new BigDecimal("2.2925")))
            .forEach((k,v)->cells.add(new LecteurBilan.Cellule(k,v,false)));
        var b=new LecteurBilan.Bilan(2025,0,0,"Test",Map.of(),BigDecimal.ZERO,
            List.of(new LecteurBilan.Poste("NUMERIQUE",cells)),List.of(),List.of(),List.of());
        var demandes=List.of(new FacteurManquant(2025,"NUMERIQUE","Télévision - grande 55 pouces","kgCO2e/produit"),
            new FacteurManquant(2025,"NUMERIQUE","Autre numérique en €","kgCO2e/€"),
            new FacteurManquant(2025,"NUMERIQUE","Autre numérique en €","kgCO2e/produit"));
        var p=FacteursRecalculHistorique.proposer(b,demandes);
        assertEquals(new BigDecimal("500"),p.get(0).facteur().valeur());
        assertEquals(new BigDecimal("0.917"),p.get(1).facteur().valeur());
        assertNull(p.get(2).facteur());
        cells.removeIf(c->c.adresse().equals("G28"));cells.add(new LecteurBilan.Cellule("G28",BigDecimal.ONE,false));
        assertNull(FacteursRecalculHistorique.proposer(b,List.of(demandes.get(1))).get(0).facteur());
    }
    @Test void facteursInternationauxSeulementSiTrajetsEtTotauxVerifies(){
        var cells=new ArrayList<LecteurBilan.Cellule>();
        Map.<String,Object>ofEntries(Map.entry("C6","PROS"),Map.entry("E6","STAGES ETUDIANTS"),
            Map.entry("G6","SEMESTRES ETUDIANTS"),Map.entry("I6","Formation continue / exec"),
            Map.entry("C7","Avion"),Map.entry("D7","Train"),Map.entry("E7","Avion"),Map.entry("F7","Train"),
            Map.entry("G7","Avion"),Map.entry("H7","Train"),Map.entry("I7","Avion"),Map.entry("J7","Train"),
            Map.entry("L6","EGES moyen avion"),Map.entry("M6","EGES moyen avion trainées"),
            Map.entry("N6","EGES moyen train nombre"),Map.entry("P6","EGES total"),
            Map.entry("Q6","EGES total avec trainées de condensation"),Map.entry("B20","Grèce"),
            Map.entry("I20",BigDecimal.TEN),Map.entry("L20",new BigDecimal("199.1")),
            Map.entry("M20",new BigDecimal("338.47")),Map.entry("P20",new BigDecimal("3.982")),
            Map.entry("Q20",new BigDecimal("6.7694")))
            .forEach((k,v)->cells.add(new LecteurBilan.Cellule(k,v,false)));
        var b=new LecteurBilan.Bilan(2024,0,0,"Test",Map.of(),BigDecimal.ZERO,
            List.of(new LecteurBilan.Poste("MOB INTERNATIO",cells)),List.of(),List.of(),List.of());
        var demandes=List.of(new FacteurManquant(2024,"MOBILITE LONGUE DISTANCE - Avion","Grece",null),
            new FacteurManquant(2024,"MOBILITE LONGUE DISTANCE - Train en nombre","Grece",null));
        var p=FacteursRecalculHistorique.proposer(b,demandes);
        assertEquals(new BigDecimal("199.1"),p.get(0).facteur().valeur());
        assertEquals("MOB INTERNATIO!L20",p.get(0).facteur().source());
        assertNull(p.get(1).facteur());
        cells.removeIf(c->c.adresse().equals("Q20"));
        cells.add(new LecteurBilan.Cellule("Q20",BigDecimal.ONE,false));
        assertNull(FacteursRecalculHistorique.proposer(b,demandes).get(0).facteur());
    }
    @Test void prioriteSeulementSiLeResultatEstReproductibleEtDansLeBilan() {
        var cellules=new ArrayList<LecteurBilan.Cellule>();
        Map.of("D4","Facteur d'émissions (kgCO2e/tonne)","E4","Emissions évitées (kgCO2e/tonnes)",
            "A6","Cartons","C6","Incinération","D6",new BigDecimal("120"),"E6",new BigDecimal("260"),
            "B6",BigDecimal.TEN,"F6",new BigDecimal("1.2"),"G6",BigDecimal.ONE)
            .forEach((k,v)->cellules.add(new LecteurBilan.Cellule(k,v,false)));
        var b=new LecteurBilan.Bilan(2025,0,0,"Test",Map.of(),BigDecimal.ZERO,List.of(new LecteurBilan.Poste("DECHETS",cellules)),List.of(),List.of(),List.of());
        var fs=FacteursRecalculHistorique.verifies(b);
        assertEquals(1,fs.size());
        assertEquals("DECHETS!D6",fs.get(0).source());
        var decision=new FacteursRecalculHistorique.Decision(fs.get(0),"admin","date","import",true);
        try(var c=FacteursRecalculHistorique.ouvrir(2025,List.of(decision))){
            assertNotNull(FacteursRecalculHistorique.prioritaire(2025,"Cartons","Incinération","produit"));
            assertNull(FacteursRecalculHistorique.prioritaire(2024,"Cartons","Incinération","produit"));
        }
        assertNull(FacteursRecalculHistorique.prioritaire(2025,"Cartons","Incinération","produit"));
    }
}
