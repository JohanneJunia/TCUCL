package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import tcucl.back_tcucl.entity.onglet.mobInternationale.enums.EnumMobInternationale_Pays;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto.FacteurManquant;

class HistoriqueGeneralisationTest {
    private static BigDecimal n(String s){return new BigDecimal(s);}
    private static Map<String,Object> decaler(Map<String,String> entetes,int d){
        var v=new HashMap<String,Object>();
        entetes.forEach((k,s)->v.put(k.substring(0,1)+(Integer.parseInt(k.substring(1))+d),s));
        return v;
    }
    private static LecteurBilan.Bilan bilan(String feuille,Map<String,Object> v){
        return new LecteurBilan.Bilan(2024,0,0,"Autre établissement",Map.of(),BigDecimal.ZERO,
            List.of(new LecteurBilan.Poste(feuille,v.entrySet().stream()
                .map(e->new LecteurBilan.Cellule(e.getKey(),e.getValue(),false)).toList())),
            List.of(),new ArrayList<>(),new ArrayList<>());
    }
    @Test void mobiliteDecaleeEtVariantesDeLibelles(){
        var v=decaler(FormatHistorique.MOBILITE,13);
        v.put("B22","  éTHIOPHIE  ");v.put("C22",n("5"));
        v.put("B23","GUATELAMA");v.put("E23",n("3"));
        v.put("B24","Écosse");v.put("C24",n("2"));
        v.put("B25","Destination inconnue");v.put("C25",n("7"));
        var b=bilan("MOB INTERNATIO",v);
        var p=ImportPatrimoine.lire(b.postes().get(0),v,b);
        assertEquals(3,p.size(),b.avertissements().toString());
        assertEquals(EnumMobInternationale_Pays.ECOSSE,FormatHistorique.pays("Ecosse"));
        assertNotEquals(FormatHistorique.pays("Royaume-Uni"),FormatHistorique.pays("Écosse"));
        assertNull(FormatHistorique.pays("Destination inconnue"));
        assertFalse(FormatHistorique.texte("Nombre de m","Nombre de m²"));
        assertTrue(FormatHistorique.texte("Nombre de m2","Nombre de m²"));
        assertTrue(b.avertissements().stream().anyMatch(s->s.contains("B25")));
    }
    @Test void doubleEnteteNeDeclencheAucunTransfert(){
        var v=decaler(FormatHistorique.MOBILITE,0);
        v.putAll(decaler(FormatHistorique.MOBILITE,40));
        v.put("B9","Italie");v.put("C9",n("2"));
        var b=bilan("MOB INTERNATIO",v);
        assertTrue(ImportPatrimoine.lire(b.postes().get(0),v,b).isEmpty());
        assertTrue(b.avertissements().stream().anyMatch(s->s.contains("ambiguë")));
    }
    @Test void numeriqueDecaleUniteControlee(){
        var v=decaler(FormatHistorique.NUMERIQUE,11);
        v.put("F19","Facteur d'émissions (kgCO2e/produit)");v.put("G19","Emissions GES (TCO2e/an)");
        v.put("A20","Autre numérique en €");v.put("B20",n("12500.50"));v.put("C20",n("5"));
        v.put("F20",n("1"));v.put("G20",n("2.5001"));
        var b=bilan("NUMERIQUE",v);
        assertEquals(1,ImportListesHistoriques.comparer(null,0,0,b,false).size());
        var demande=new FacteurManquant(2024,"NUMERIQUE","Autre numérique en €","kgCO2e/€");
        assertEquals(n("1"),FacteursRecalculHistorique.proposer(b,List.of(demande)).get(0).facteur().valeur());
        v.put("F19","Facteur en tonnes");
        assertNull(FacteursRecalculHistorique.proposer(bilan("NUMERIQUE",v),List.of(demande)).get(0).facteur());
    }
    @Test void parkingAnnuelSansSurfaceMaisPasEstimationSansSurface(){
        var v=decaler(FormatHistorique.PARKINGS,9);
        v.put("B16","Parking mesuré");v.put("C16","2019-01-01");v.put("D16","Oui");v.put("E16",n("12.5"));
        v.put("B17","Parking estimé");v.put("C17","2019-01-01");v.put("D17","Non");
        var b=bilan("PARKINGS",v);
        var p=ImportPatrimoine.lire(b.postes().get(0),v,b);
        assertEquals(1,p.size(),b.avertissements().toString());
        assertNull(p.get(0).valeurs().get(5));
        assertTrue(b.avertissements().stream().anyMatch(s->s.contains("B17")));
    }
    @Test void textileDecaleNeSeConfondPasAvecLesAchatsDeServices(){
        var v=new HashMap<String,Object>(Map.of("B31","Nombre","A32","Chemise","B32",n("9")));
        var b=bilan("ACHATS",v);
        var p=ChampsHistoriques.comparer(null,0,b,false);
        assertTrue(p.stream().anyMatch(c->c.cle().equals("ACHATS_V2!B27")&&c.source().contains("B32")&&c.proposee().intValue()==9));
        v.put("B31","Tonnes");
        assertFalse(ChampsHistoriques.comparer(null,0,bilan("ACHATS",v),false).stream().anyMatch(c->c.cle().equals("ACHATS_V2!B27")));
    }
    @Test void mobilierSansDateDateConventionnelleSeulementSiLeClasseurLAmortit(){
        var v=new HashMap<String,Object>(Map.of("B44","Nombre","C44","Poids du produit idéalement","D44","Durée d'amortissement",
            "E44","Emissions de GES précises connues?","F44","Emissions réelles par produit (kgCO2e)",
            "G44","Emissions GES (TCO2e/an)","L44","Facteur d'émissions (kgCO2e/produit)"));
        String libelle=tcucl.back_tcucl.entity.onglet.batiment.enums.EnumBatiment_Mobilier.ASPIRATEUR_CLASSIQUE.getLibelle();
        v.put("A45",libelle);v.put("B45",n("10"));v.put("D45",n("5"));v.put("E45","Non");v.put("L45",n("500"));v.put("G45",n("1"));
        var b=bilan("BATIMENTS",v);
        // Pas de colonne date dans le modèle : un bien amorti dans le résultat du classeur est daté au 1er janvier du bilan.
        var sansDate=ImportPatrimoine.lire(b.postes().get(0),v,b);
        assertEquals(1,sansDate.size(),b.avertissements().toString());
        assertTrue(sansDate.get(0).valeurs().contains(b.annee()+"-01-01"));
        assertTrue(b.avertissements().stream().anyMatch(a->a.contains("BATIMENTS!B45")&&a.contains("date conventionnelle")));
        // Résultat annuel incohérent avec le facteur : aucune date n'est inventée.
        v.put("G45",n("2"));
        assertTrue(ImportPatrimoine.lire(b.postes().get(0),v,b).isEmpty());
        v.put("G45",n("1"));
        v.put("DATE45","2025-01-01");
        assertTrue(ImportPatrimoine.lire(b.postes().get(0),v,b).isEmpty());
        v.put("DATE45","2022-01-01");
        assertEquals(1,ImportPatrimoine.lire(b.postes().get(0),v,b).size(),b.avertissements().toString());
        v.put("L44","kgCO2e/kg");
        assertTrue(ImportPatrimoine.lire(b.postes().get(0),v,b).isEmpty());
    }
    @Test void batimentsHomonymesDistinguesParLeursCaracteristiques(){
        var v=new HashMap<String,Object>(Map.of("A7","Nom /adresse","B7","Date construction","C7","Date dernière grosse rénovation",
            "E7","ACV bâtiment réalisée ?","F7","Emissions de GES réelles (TCO2e)","G7","Type de bâtiment","H7","Surface en m²","J7","Type de structure"));
        for(var r:List.of(List.of(8,"Bâtiment A",n("1992"),n("6000")),List.of(9,"Bâtiment A",n("2017"),n("8000")),
                List.of(10,"Bâtiment B",n("2014"),n("5400")))){
            int l=(Integer)r.get(0);
            v.put("A"+l,r.get(1));v.put("B"+l,r.get(2));v.put("E"+l,"Non");v.put("G"+l,"Enseignement");v.put("H"+l,r.get(3));v.put("J"+l,"Béton");
        }
        var b=bilan("BATIMENTS",v);
        var p=ImportPatrimoine.lire(b.postes().get(0),v,b).stream().filter(x->x.poste().equals("BATIMENTS")).toList();
        assertEquals(3,p.size(),b.avertissements().toString());
        assertEquals("Bâtiment A (construit en 1992, 6000 m²)",p.get(0).valeurs().get(0));
        assertEquals("Bâtiment A (construit en 2017, 8000 m²)",p.get(1).valeurs().get(0));
        assertEquals("Bâtiment B",p.get(2).valeurs().get(0),"nom unique conservé tel quel");
        var lignes=ImportListesHistoriques.comparer(null,0,0,b,false);
        assertTrue(lignes.stream().filter(x->x.poste().equals("BATIMENTS")).noneMatch(ImportListesHistoriques.Proposition::listeOccupee),lignes.toString());
        // Deux lignes strictement identiques restent indiscernables : pas de fusion ni de création automatique.
        v.put("B9",n("1992"));v.put("H9",n("6000"));
        var b2=bilan("BATIMENTS",v);
        var doublons=ImportListesHistoriques.comparer(null,0,0,b2,false).stream().filter(x->x.poste().equals("BATIMENTS")).toList();
        assertEquals(2,doublons.stream().filter(ImportListesHistoriques.Proposition::listeOccupee).count(),doublons.toString());
    }
    @Test void entretienSansNomReprisSousUneIdentiteDeriveeDeSaLigne(){
        var v=new HashMap<String,Object>(Map.of("A24","Nom / adresse","B24","Type de travaux","C24","Date travaux","D24","ACV rénovation réalisée ?",
            "F24","Type de bâtiment","G24","Surface concernée","H24","Durée d'amortissement"));
        for(int r:List.of(25,26)){
            v.put("B"+r,"Chauffage, ventilation, climatisation");v.put("C"+r,"2024-09-01T00:00");v.put("D"+r,"Non");
            v.put("F"+r,"Enseignement");v.put("G"+r,n("9343"));v.put("H"+r,n("5"));
        }
        v.put("A26","IC2");
        var b=bilan("BATIMENTS",v);
        var p=ImportPatrimoine.lire(b.postes().get(0),v,b).stream().filter(x->x.poste().equals("ENTRETIENS")).toList();
        assertEquals(2,p.size(),b.avertissements().toString());
        assertEquals("Entretien sans nom · Chauffage, ventilation, climatisation · 2024-09-01 (BATIMENTS!A25)",p.get(0).valeurs().get(0));
        assertEquals("IC2",p.get(1).valeurs().get(0));
        assertTrue(b.avertissements().stream().anyMatch(a->a.startsWith("BATIMENTS!A25 : entretien sans nom")));
    }
}
