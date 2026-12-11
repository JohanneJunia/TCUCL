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
    @Test void formationContinueImporteeSansConfondreLesColonnesDeCalcul(){
        var v=voyages();
        v.put("I6","Formation continue / exec");v.put("I7","Avion");v.put("J7","Train");
        v.put("B9","Italie");v.put("I9",BigDecimal.TEN);v.put("J9",BigDecimal.ONE);
        var b=bilan("MOB INTERNATIO",v);
        var lignes=ImportPatrimoine.lire(b.postes().get(0),v,b);
        assertEquals(1,lignes.size());
        assertEquals(List.of(0,0,0,0,0,0,10,1),lignes.get(0).valeurs().subList(1,9));
        assertTrue(ImportListesHistoriques.rapprochement("VOYAGES"));
    }
    @Test void restaurationDecaleeEtTextileSansConfusionDeLignes(){
        var v=new HashMap<String,Object>();
        v.put("A42","POSTE RESTAURATION");v.put("B47","Nombre");v.put("B51","Nombre de repas");v.put("B61","Poids en tonnes");
        String[] a={"Bœuf/agneau / mouton","Poulet","Café","Chocolat","Beurre","Viandes - moyenne","Produits sucrés - moyenne","Poissons - moyenne","Fromages - moyenne","Oléagineux - moyenne","Matières grasses - moyenne","Boissons - moyenne","Œufs","Céréales - moyenne","Légumes - moyenne","Fruits - moyenne","Légumineuse - moyenne"};
        for(int i=0;i<a.length;i++)v.put("A"+(62+i),a[i]);
        v.put("B63",BigDecimal.TEN);
        v.put("A24","POSTE ACHATS - TEXTILE");v.put("B26","Nombre");v.put("A27","Chemise");v.put("B27",BigDecimal.valueOf(5));
        var b=bilan("ACHATS",v);
        var champs=ChampsHistoriques.comparer(null,0,b,false);
        assertTrue(champs.stream().anyMatch(c->c.cle().equals("REST:poulet_tonnes")&&c.proposee().compareTo(BigDecimal.TEN)==0),b.avertissements().toString());
        assertTrue(champs.stream().anyMatch(c->c.cle().equals("ACHATS_V2!B27")&&c.proposee().intValue()==5));
        assertFalse(champs.stream().anyMatch(c->c.cle().equals("ACHATS!B27")));
    }
    @Test void montantNumeriqueDecimalEtQuantitesPhysiquesEntieres(){
        var v=new HashMap<String,Object>(Map.of("B8","Nombre","C8","Durée d'amortissement",
            "D8","Emissions de GES précises connues?","E8","Emissions réelles par produit (kgCO2e)",
            "F8","Facteur d'émissions (kgCO2e/produit)","G8","Emissions GES (TCO2e/an)","A28","Autre numérique en €",
            "B28",new BigDecimal("910481.92"),"C28",BigDecimal.valueOf(5),"F28",new BigDecimal("0.917")));
        v.put("G28",new BigDecimal("166.982384128"));
        var b=bilan("NUMERIQUE",v);
        var lignes=ImportListesHistoriques.comparer(null,0,0,b,false);
        assertEquals(1,lignes.size());assertEquals(910481.92,((Number)lignes.get(0).valeurs().get(1)).doubleValue(),0.000001);
        var eq=new tcucl.back_tcucl.entity.onglet.numerique.EquipementNumerique();
        eq.setNombre(910481.92);
        eq.setEquipement(tcucl.back_tcucl.entity.onglet.numerique.enums.EnumNumerique_Equipement.AUTRE_NUMERIQUE_EN_EUROS);
        assertTrue(eq.isNombreValide());
        eq.setEquipement(tcucl.back_tcucl.entity.onglet.numerique.enums.EnumNumerique_Equipement.ECRAN);
        assertFalse(eq.isNombreValide());
    }
}
