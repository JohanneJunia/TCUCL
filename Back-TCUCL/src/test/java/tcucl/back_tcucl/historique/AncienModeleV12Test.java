package tcucl.back_tcucl.historique;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Conversion d'un classeur fictif de l'ancien modèle (version 1.2) vers la structure actuelle. */
class AncienModeleV12Test {
    private static final Map<String,Map<String,Object>> ANCIEN=new LinkedHashMap<>();
    private static void put(String feuille,Object... kv){
        var m=ANCIEN.computeIfAbsent(feuille,k->new LinkedHashMap<>());
        for(int i=0;i<kv.length;i+=2)m.put((String)kv[i],kv[i+1] instanceof Number n&&!(n instanceof BigDecimal)?new BigDecimal(n.toString()):kv[i+1]);
    }
    private static Map<String,List<LecteurBilan.Cellule>> classeur(){
        ANCIEN.clear();
        put("ENERGIE","D4","En MWh PCS","E4","En m3","H4","Emissions GES (TCO2e)","A5","Consommation de Gaz (DJU)",
            "A9","Consommation Electricité pour le chauffage","A10","Consommation Electricité spécifique","A11","Consommation d'eau",
            "A13","Total - poste fluides","D10",1200,"F10",50,"H10",60);
        put("EMISSIONS FUGITIVES","B4","Description machine","C4","Type de fluide","E4","Quantité fluides (en kg)",
            "F4","Taux de fuite connu ?","H4","Type de machine","A46","Total - poste énergie","B5","groupe froid","C5","R410a");
        put("MOBILITE DOM-TRAV","B7","Nb km salariés","C7","Nb km étudiants","A8","Voiture thermique","A9","Voiture électrique",
            "A10","Moto","A17","Marche à pied","A19","Total - poste mobilité France","B8",1000);
        put("BATIMENTS","B6","Nom /adresse","C6","Date construction","D6","ACV bâtiment réalisée ?","G6","Surface en m²",
            "H6","Type de structure","B31","Nombre","A32","Armoire","A59","Autre mobilier en Tonnes","A23","Total - poste bâtiment",
            "B7","Bâtiment fictif","C7",2020,"D7","Non","F7","Enseignement","G7",1000,"H7","Béton");
        put("PARKINGS","B6","Nom /adresse","C6","Date construction","H6","Type de structure","A23","Total - poste bâtiment");
        put("AUTO","B6","Modèle / immatriculation","C6","Type véhicule","D6","Nombre de véhicules identiques",
            "H6","Nombre de kilomètres PAR VOITURE (km/an)","A23","Total - poste bâtiment","C23",1.5,"B7","Véhicule fictif","H7",5000);
        put("NUMERIQUE","B8","Nombre","C8","Durée d'amortissement","A9","Ecran","A28","Autre numérique en €","C30",10);
        put("AUTRES IMMOB","D5","Emissions GES connues ?","A11","Total - poste photovoltaïque","A20","Groupes électrogènes",
            "A7","Panneaux","B7",100,"C7",25);
        put("ACHATS","B4","Nombre","C4","Quantité en Tonnes","D4","Quantité en €",
            "A5","Papier (en nb ramettes de 500 feuilles A4 ou en tonnes)","A12","Produits pharmaceutiques","A13","Total - poste achats",
            "A17","POSTE ACHATS - TEXTILE","A36","POSTE RESTAURATION","A71","Total - poste restauration");
        put("DECHETS","A5","Ordures ménagères","B4","Quantité (Tonnes)","A11","Total - poste bâtiment");
        put("AUTRES DEPLACEMENTS","A4","Destination","C4","Professionnel (en km)","D4","Stages (en km)","E4","Etudes à l'étranger (en km)",
            "G4","Emissions GES (TCO2e)","A6","Voiture thermique","A7","Voiture électrique","A8","Train","B15","France - train régional",
            "B16","France - train grandes lignes","A18","Autocar","A20","Avion","C19","Nombre départs pros","A135","Total - poste mobilité internationale",
            "C6",1000,"D6",500,"F6",0.2,"G6",0.3,
            "B8","Allemagne","C8",100,"F8",0.05,"G8",0.005,
            "B20","Allemagne","C20",2,"D20",1,"F20",70,"G20",0.42,
            "B21","Belgique","C21",1,"F21",10,"G21",0.02);
        var out=new HashMap<String,List<LecteurBilan.Cellule>>();
        ANCIEN.forEach((f,m)->out.put(f,m.entrySet().stream().map(e->new LecteurBilan.Cellule(e.getKey(),e.getValue(),false)).toList()));
        return out;
    }
    private static Map<String,Object> feuille(List<LecteurBilan.Poste> postes,String nom){
        var m=new HashMap<String,Object>();
        postes.stream().filter(p->p.nom().equals(nom)).findFirst().orElseThrow().cellules().forEach(c->m.put(c.adresse(),c.valeur()));
        return m;
    }
    private static Map<String,Object> accueil(){
        var a=new HashMap<String,Object>();
        a.put(LecteurBilan.cle("Déplacements professionnels, stages et césures"),new BigDecimal("1.0"));
        return a;
    }

    @Test void reconnaitreLAncienModele(){
        assertTrue(AncienModeleV12.reconnu(Set.of("ACCUEIL","AUTRES DEPLACEMENTS","ENERGIE")));
        assertFalse(AncienModeleV12.reconnu(Set.of("ACCUEIL","AUTRES DEPLACEMENTS","AUTRE MOB FR","MOB INTERNATIO")));
        assertFalse(AncienModeleV12.reconnu(Set.of("ACCUEIL","AUTRE MOB FR","MOB INTERNATIO")));
    }

    @Test void deplacerLesCellulesSelonLesZonesVerifiees(){
        var alertes=new ArrayList<String>();var erreurs=new ArrayList<String>();
        var postes=AncienModeleV12.convertir(classeur(),accueil(),alertes,erreurs);
        assertEquals(List.of(),erreurs);
        var e=feuille(postes,"ENERGIE");
        assertEquals(new BigDecimal("1200"),e.get("D12"));
        assertEquals(new BigDecimal("50"),e.get("G12"));
        assertEquals("Consommation de Gaz",e.get("A7"),"libellé équivalent : celui du modèle courant");
        var m=feuille(postes,"MOBILITE DOM-TRAV");
        assertEquals(new BigDecimal("1000"),m.get("B9"));
        var bat=feuille(postes,"BATIMENTS");
        assertEquals("Bâtiment fictif",bat.get("A8"));
        assertEquals(new BigDecimal("1000"),bat.get("H8"));
        assertEquals("Béton",bat.get("J8"));
        assertNull(bat.get("E9"),"aucune donnée d'un classeur rempli ne vient du gabarit");
        assertNull(bat.get("B25"),"entretiens absents de l'ancien modèle");
        assertEquals("Total - poste bâtiment",bat.get("A19"));
        assertEquals(new BigDecimal("5000"),feuille(postes,"AUTO").get("E7"));
        assertEquals(new BigDecimal("10"),feuille(postes,"NUMERIQUE").get("C47"));
        assertEquals("Non",feuille(postes,"AUTRES IMMOB").get("D7"));
        assertTrue(alertes.stream().anyMatch(a->a.contains("AUTRES IMMOB!D7")));
    }

    @Test void repartirLesAutresDeplacements(){
        var alertes=new ArrayList<String>();var erreurs=new ArrayList<String>();var acc=accueil();
        var postes=AncienModeleV12.convertir(classeur(),acc,alertes,erreurs);
        var fr=feuille(postes,"AUTRE MOB FR");
        assertEquals(new BigDecimal("1000"),fr.get("E9"));
        assertEquals(new BigDecimal("500"),fr.get("G9"));
        assertEquals(0,new BigDecimal("0.2").compareTo((BigDecimal)fr.get("I9")));
        var mi=feuille(postes,"MOB INTERNATIO");
        assertEquals("Allemagne",mi.get("B10"));
        assertEquals(new BigDecimal("2"),mi.get("C10"));
        assertEquals(BigDecimal.ONE,mi.get("E10"));
        assertEquals(0,new BigDecimal("119").compareTo((BigDecimal)mi.get("K10")),"traînées ×1,7");
        assertEquals(0,BigDecimal.TEN.compareTo((BigDecimal)mi.get("K12")),"Belgique : traînées ×1 dans le modèle actuel");
        assertEquals(new BigDecimal("1601"),mi.get("I9"),"distance du modèle courant");
        assertEquals(0,new BigDecimal("0.3").compareTo((BigDecimal)acc.get(LecteurBilan.cle("Autres déplacements France"))));
        assertEquals(0,new BigDecimal("0.7").compareTo((BigDecimal)acc.get(LecteurBilan.cle("Déplacements internationaux"))));
        assertFalse(acc.containsKey(LecteurBilan.cle("Déplacements professionnels, stages et césures")));
    }

    @Test void refuserUneStructureNonReconnueOuTropLongue(){
        var c=classeur();
        var energie=new ArrayList<>(c.get("ENERGIE"));
        energie.removeIf(x->x.adresse().equals("A10"));
        energie.add(new LecteurBilan.Cellule("A10","Autre chose",false));
        c.put("ENERGIE",energie);
        var bat=new ArrayList<>(c.get("BATIMENTS"));
        bat.add(new LecteurBilan.Cellule("B18","Bâtiment 12",false));
        c.put("BATIMENTS",bat);
        var erreurs=new ArrayList<String>();
        var postes=AncienModeleV12.convertir(c,accueil(),new ArrayList<>(),erreurs);
        assertTrue(erreurs.stream().anyMatch(e->e.contains("onglet ENERGIE : structure non reconnue (A10)")));
        assertTrue(postes.stream().noneMatch(p->p.nom().equals("ENERGIE")));
        assertTrue(erreurs.stream().anyMatch(e->e.contains("BATIMENTS!B18")&&e.contains("capacité")));
    }

    @Test void repartirLesFacteursDeMobilite(){
        var avion=AncienModeleV12.facteur(new LecteurBilan.LigneFacteur("B127","MOBILITE LONGUE DISTANCE","Avion Belgique","kgCO2e/aller",new BigDecimal("7.2")));
        assertEquals("MOBILITE LONGUE DISTANCE - Avion",avion.categorie());
        assertEquals("Belgique",avion.type());
        var train=AncienModeleV12.facteur(new LecteurBilan.LigneFacteur("B105","MOBILITE LONGUE DISTANCE","Train Belgique","kgCO2e/passager.km",BigDecimal.ONE));
        assertEquals("MOBILITE LONGUE DISTANCE - Train en distance",train.categorie());
        assertEquals("Belgique",train.type());
        var ter=AncienModeleV12.facteur(new LecteurBilan.LigneFacteur("B111","MOBILITE LONGUE DISTANCE","Train France - train régional","kgCO2e/passager.km",BigDecimal.ONE));
        assertEquals("Train France - train régional",ter.type());
        var voiture=new LecteurBilan.LigneFacteur("B102","MOBILITE LONGUE DISTANCE","Voiture thermique","kgCO2e/passager.km",BigDecimal.ONE);
        assertSame(voiture,AncienModeleV12.facteur(voiture));
    }

    @Test void lireAnneeEtEffectifsDeLAncienAccueil(){
        var alertes=new ArrayList<String>();var erreurs=new ArrayList<String>();
        assertEquals(2024,LecteurBilan.annee("2024 (données 2023/2024)",alertes,erreurs));
        assertEquals(2025,LecteurBilan.annee("2024-2025",alertes,erreurs));
        assertEquals(List.of(),erreurs);
        LecteurBilan.annee("2023 ou 2025",alertes,erreurs);
        assertEquals(1,erreurs.size());
        var accueil=new HashMap<String,Object>(Map.of("X","120 salariés - 1500 étudiants"));
        erreurs.clear();
        assertEquals(120,LecteurBilan.effectif(accueil,"Nombre de salariés","SALARI",alertes,erreurs));
        assertEquals(1500,LecteurBilan.effectif(accueil,"Nombre d'étudiants","ETUDIANT",alertes,erreurs));
        assertEquals(List.of(),erreurs);
    }
}
