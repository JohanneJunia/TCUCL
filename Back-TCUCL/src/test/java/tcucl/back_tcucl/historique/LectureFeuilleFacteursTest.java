package tcucl.back_tcucl.historique;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto.FacteurManquant;
import static org.junit.jupiter.api.Assertions.*;

/** Feuille FACTEURS EMISSION fictive reproduisant la mise en page du modèle normalisé (valeurs inventées). */
class LectureFeuilleFacteursTest {
    private static void ligne(XSSFSheet s,int r,Object... valeurs){
        var row=s.getRow(r-1)==null?s.createRow(r-1):s.getRow(r-1);
        for(int c=0;c<valeurs.length;c++){
            if(valeurs[c] instanceof Number n)row.createCell(c).setCellValue(n.doubleValue());
            else if(valeurs[c] instanceof String t)row.createCell(c).setCellValue(t);
        }
    }
    private static void fusion(XSSFSheet s,String plage){s.addMergedRegion(CellRangeAddress.valueOf(plage));}
    static byte[] classeur() throws Exception {
        try(var wb=new XSSFWorkbook();var out=new ByteArrayOutputStream()){
            var s=wb.createSheet("FACTEURS EMISSION");
            ligne(s,3,"EMISSIONS FUGITIVES");fusion(s,"A3:F3");
            ligne(s,4,"R32",100,"kgCO2e/kg de fuite fluide");
            ligne(s,5,"R134a",200);
            ligne(s,6,"R407a",300);
            ligne(s,7,"R407a",400);
            fusion(s,"C4:C7");
            ligne(s,8,"Armoire",0.5,"Taux de fuite %/an");
            ligne(s,9,"DRV",0.25);fusion(s,"C8:C9");
            ligne(s,10,"MOBILITE DOMICILE - TRAVAIL");fusion(s,"A10:F10");
            ligne(s,11,"Voiture thermique",0.2,"kgCO2e/passager.km");
            ligne(s,12,"Bus",0.1);
            ligne(s,13,"Marche à pied",0);fusion(s,"C11:C13");
            ligne(s,14,"MOBILITE LONGUE DISTANCE");fusion(s,"A14:F14");
            ligne(s,15,"Voiture thermique",0.3,"kgCO2e/passager.km");
            ligne(s,16,"TRAIN en distance");
            ligne(s,17,"Belgique",0.04);fusion(s,"C15:C17");
            ligne(s,18,"TRAIN en NOMBRE");
            ligne(s,19,"Belgique",5);
            ligne(s,20,"MOBILIER");fusion(s,"A20:F20");
            ligne(s,21,"Armoire",900,"kgCO2e/produit");
            ligne(s,22,null,3,"kgCO2e/kg produit");fusion(s,"A21:A22");
            ligne(s,23,"RESTAURATION - METHODE RAPIDE");fusion(s,"A23:F23");
            ligne(s,24,"Alimentation régime classique",1500,"kgCO2e/personne.an");
            ligne(s,25,"BATIMENTS");fusion(s,"A25:F25");
            ligne(s,26,"Emissions de GES en kgCO2e/m²","Béton","Mixte ","Bois");
            ligne(s,27,"Bureaux",1000,900,800);
            ligne(s,28,"Autre",700,600,500);
            ligne(s,29,"PARKINGS ET VOIRIES");fusion(s,"A29:F29");
            ligne(s,30,"Emissions de GES en kgCO2e/m²","Béton armé","Bitume","Semi rigide");
            ligne(s,31,"Parking",300,70,160,"Source");
            wb.write(out);return out.toByteArray();
        }
    }
    private static Map<String,LecteurBilan.LigneFacteur> parAdresse(LecteurBilan.Bilan b){
        var m=new HashMap<String,LecteurBilan.LigneFacteur>();b.facteurs().forEach(f->m.put(f.adresse(),f));return m;
    }
    @Test void uniteEtLibelleFusionnesSousTitresEtTableaux() throws Exception {
        var b=new LecteurBilan().lire(classeur());
        var f=parAdresse(b);
        assertEquals("kgCO2e/kg de fuite fluide",f.get("B5").unite());
        assertEquals("EMISSIONS FUGITIVES",f.get("B5").categorie());
        assertEquals("Taux de fuite %/an",f.get("B9").unite());
        assertEquals("kgCO2e/passager.km",f.get("B12").unite());
        assertEquals("MOBILITE LONGUE DISTANCE - Train en distance",f.get("B17").categorie());
        assertEquals("kgCO2e/passager.km",f.get("B17").unite());
        assertEquals("MOBILITE LONGUE DISTANCE - Train en nombre",f.get("B19").categorie());
        assertEquals("",f.get("B19").unite(),"aucune unité affichée : aucune unité inventée");
        assertEquals("Armoire",f.get("B22").type());
        assertEquals("kgCO2e/kg produit",f.get("B22").unite());
        assertEquals("RESTAURATION - METHODE RAPIDEE",f.get("B24").categorie(),"libellé de l'application malgré la variante d'orthographe");
        assertEquals("BATIMENTS - Bureaux",f.get("C27").categorie());
        assertEquals("MIXTE",f.get("C27").type());
        assertEquals(0,new BigDecimal("900").compareTo(f.get("C27").valeur()));
        assertEquals("BATIMENTS - Autres",f.get("B28").categorie());
        assertEquals("kgCO2e/m²",f.get("B28").unite());
        assertEquals("PARKINGS ET VOIRIES - Parking",f.get("C31").categorie());
        assertEquals("BITUME",f.get("C31").type());
        assertEquals("BETON_ARME",f.get("B31").type());
        assertNull(f.get("E31"),"texte hors tableau ignoré");
    }
    @Test void seulsLesFacteursSansDoublonContradictoireSontAdoptes() throws Exception {
        var b=new LecteurBilan().lire(classeur());
        var adoptes=FacteursRecalculHistorique.sansAmbiguite(b);
        assertTrue(adoptes.stream().noneMatch(x->x.type().equals("R407a")),"deux valeurs différentes : arbitrage manuel");
        assertTrue(adoptes.stream().anyMatch(x->x.type().equals("R134a")&&x.valeur().compareTo(new BigDecimal("200"))==0));
        assertTrue(adoptes.stream().anyMatch(x->x.type().equals("Marche à pied")&&x.valeur().signum()==0),"un zéro écrit dans le modèle est une valeur");
        var decisions=adoptes.stream().map(x->new FacteursRecalculHistorique.Decision(x,"import","date","classeur",false)).toList();
        int annee=b.annee();
        try(var c=FacteursRecalculHistorique.ouvrir(annee,decisions)){
            assertNull(FacteursRecalculHistorique.prioritaire(annee,"BATIMENTS - Bureaux","BETON",null),"jamais prioritaire sur le référentiel");
            assertEquals(1000f,FacteursRecalculHistorique.secours(annee,"BATIMENTS - Bureaux","BETON",null).getFacteurEmission());
            assertEquals(70f,FacteursRecalculHistorique.secours(annee,"PARKINGS ET VOIRIES - Parking","BITUME",null).getFacteurEmission());
            assertEquals(0.1f,FacteursRecalculHistorique.secours(annee,"MOBILITE DOMICILE - TRAVAIL","Bus","kgCO2e/passager.km").getFacteurEmission());
            assertNull(FacteursRecalculHistorique.secours(annee,"MOBILIER","Armoire",null),"deux unités pour le même type : la recherche sans unité reste ambiguë");
            assertEquals(3f,FacteursRecalculHistorique.secours(annee,"MOBILIER","Armoire","kgCO2e/kg produit").getFacteurEmission());
            assertNull(FacteursRecalculHistorique.secours(annee,"EMISSIONS FUGITIVES","R407a","kgCO2e/kg de fuite fluide"));
        }
        var p=FacteursRecalculHistorique.proposer(b,List.of(new FacteurManquant(annee,"EMISSIONS FUGITIVES","R407a","kgCO2e/kg de fuite fluide"))).get(0);
        assertNull(p.facteur());
        assertTrue(p.constat().contains("Plusieurs"));
    }
}
