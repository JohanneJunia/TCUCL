package tcucl.back_tcucl.historique;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Lecture par libellés : un classeur fictif construit depuis le gabarit du modèle courant, puis déformé (lignes et
 * colonnes insérées, onglet renommé, libellé reformulé), doit redonner les mêmes données aux mêmes adresses.
 */
class AlignementModeleTest {
    private static final List<String> ONGLETS=LecteurBilan.POSTES.stream().filter(p->!p.equals("FACTEURS EMISSION")).toList();
    /** Données fictives, à des adresses de saisie du modèle courant. */
    private static final Map<String,Map<String,Object>> DONNEES=Map.of(
        "ENERGIE",Map.of("D12",n("1200"),"G12",n("50"),"D7",n("80"),"G7",n("205")),
        "BATIMENTS",Map.of("A8","Bâtiment fictif","B8",n("2010"),"E8","Non","G8","Enseignement","H8",n("1000"),"J8","Béton",
                           "A9","Annexe fictive","B9",n("1990"),"H9",n("250")),
        "EMISSIONS FUGITIVES",Map.of("B7","Groupe froid","C7","R410a","E7",n("12")),
        "MOB INTERNATIO",Map.of("C10",n("3")),
        "NUMERIQUE",Map.of("B9",n("5")));

    private static BigDecimal n(String s){return new BigDecimal(s);}

    private static Map<String,List<LecteurBilan.Cellule>> classeur(){
        var out=new LinkedHashMap<String,List<LecteurBilan.Cellule>>();
        for(String o:ONGLETS){
            var m=new LinkedHashMap<String,LecteurBilan.Cellule>();
            AlignementModele.gabarit().getOrDefault(o,Map.of()).forEach((a,v)->m.put(a,new LecteurBilan.Cellule(a,v,false)));
            DONNEES.getOrDefault(o,Map.of()).forEach((a,v)->m.put(a,new LecteurBilan.Cellule(a,v,false)));
            out.put(o,new ArrayList<>(m.values()));
        }
        return out;
    }
    /** Insère {@code nb} lignes avant la ligne {@code avant} (et une note dans la première). */
    private static List<LecteurBilan.Cellule> insererLignes(List<LecteurBilan.Cellule> l,int avant,int nb){
        var out=new ArrayList<LecteurBilan.Cellule>();
        for(var c:l){
            int r=AlignementModele.ligne(c.adresse()),k=AlignementModele.colonne(c.adresse());
            String a=AlignementModele.adresse(r>=avant?r+nb:r,k);
            out.add(new LecteurBilan.Cellule(a,c.valeur(),c.formule()));
        }
        out.add(new LecteurBilan.Cellule(AlignementModele.adresse(avant,0),"Note ajoutée par l'établissement",false));
        return out;
    }
    private static List<LecteurBilan.Cellule> insererColonne(List<LecteurBilan.Cellule> l,int avant,int depuisLigne){
        var out=new ArrayList<LecteurBilan.Cellule>();
        for(var c:l){
            int r=AlignementModele.ligne(c.adresse()),k=AlignementModele.colonne(c.adresse());
            out.add(new LecteurBilan.Cellule(AlignementModele.adresse(r,k>=avant&&r>=depuisLigne?k+1:k),c.valeur(),c.formule()));
        }
        return out;
    }
    private static Map<String,Object> valeurs(AlignementModele.Resultat r,String onglet){
        var m=new HashMap<String,Object>();
        r.postes().stream().filter(p->p.nom().equals(onglet)).findFirst().orElseThrow().cellules().forEach(c->m.put(c.adresse(),c.valeur()));
        return m;
    }
    private static AlignementModele.RapportOnglet rapport(AlignementModele.Resultat r,String onglet){
        return r.rapport().stream().filter(x->x.onglet().equals(onglet)).findFirst().orElseThrow();
    }
    private static void memesDonnees(AlignementModele.Resultat r,String onglet){
        var v=valeurs(r,onglet);
        DONNEES.get(onglet).forEach((a,x)->assertEquals(x,v.get(a),onglet+"!"+a));
    }

    @Test void classeurConformeReprisTelQuel(){
        var c=classeur(); var erreurs=new ArrayList<String>();
        var r=AlignementModele.aligner(c,ONGLETS,Set.of(),List.of(),erreurs);
        assertEquals(List.of(),erreurs);
        for(String o:ONGLETS){
            assertEquals("CONFORME",rapport(r,o).statut(),o);
            assertSame(c.get(o),r.postes().stream().filter(p->p.nom().equals(o)).findFirst().orElseThrow().cellules());
        }
        assertFalse(r.rapport().stream().anyMatch(AlignementModele.RapportOnglet::aVerifier));
    }

    @Test void lignesEtColonnesInsereesRecalees(){
        var c=classeur();
        c.put("ENERGIE",insererLignes(c.get("ENERGIE"),3,2));
        c.put("BATIMENTS",insererColonne(insererLignes(c.get("BATIMENTS"),5,1),3,1));
        c.put("EMISSIONS FUGITIVES",insererColonne(c.get("EMISSIONS FUGITIVES"),2,1));
        c.put("NUMERIQUE",insererLignes(c.get("NUMERIQUE"),20,3));
        var erreurs=new ArrayList<String>();
        var r=AlignementModele.aligner(c,ONGLETS,Set.of(),List.of(),erreurs);
        assertEquals(List.of(),erreurs);
        for(String o:List.of("ENERGIE","BATIMENTS","EMISSIONS FUGITIVES","NUMERIQUE")){
            assertEquals("REALIGNE",rapport(r,o).statut(),o);
            assertTrue(rapport(r,o).aVerifier());
            memesDonnees(r,o);
        }
        assertEquals("Consommation Electricité spécifique",valeurs(r,"ENERGIE").get("A12"));
        assertEquals("CONFORME",rapport(r,"MOB INTERNATIO").statut());
    }

    @Test void ongletRenommeReconnuParSonContenu(){
        var c=classeur();
        c.put("PATRIMOINE BATI",c.remove("BATIMENTS"));
        var r=AlignementModele.aligner(c,ONGLETS,Set.of(),List.of(),new ArrayList<>());
        var b=rapport(r,"BATIMENTS");
        assertEquals("PATRIMOINE BATI",b.source());
        assertTrue(b.ecarts().stream().anyMatch(e->e.type().equals("ONGLET")));
        memesDonnees(r,"BATIMENTS");
        assertTrue(r.sourcesUtilisees().contains("PATRIMOINE BATI"));
    }

    @Test void libelleApprocheSignale(){
        var c=classeur();
        var e=new ArrayList<>(c.get("ENERGIE"));
        e.replaceAll(x->x.adresse().equals("A12")?new LecteurBilan.Cellule("A12","Consommation d'électricité spécifique (hors chauffage)",false):x);
        c.put("ENERGIE",insererLignes(e,3,1));
        var r=AlignementModele.aligner(c,ONGLETS,Set.of(),List.of(),new ArrayList<>());
        assertTrue(rapport(r,"ENERGIE").ecarts().stream().anyMatch(x->x.type().equals("APPROCHE")&&x.attendu().equals("Consommation Electricité spécifique")));
        memesDonnees(r,"ENERGIE");
    }

    @Test void correspondanceDeLUtilisateurPourUnLibelleInconnu(){
        var c=classeur();
        var e=new ArrayList<>(c.get("ENERGIE"));
        e.replaceAll(x->x.adresse().equals("A12")?new LecteurBilan.Cellule("A12","Électricité hors chauffage",false):x);
        c.put("ENERGIE",insererLignes(e,3,1));
        var sans=AlignementModele.aligner(c,ONGLETS,Set.of(),List.of(),new ArrayList<>());
        assertNotEquals(n("1200"),valeurs(sans,"ENERGIE").get("D12"),"libellé inconnu : rien n'est deviné");
        assertTrue(rapport(sans,"ENERGIE").ecarts().stream().anyMatch(x->x.type().equals("NON_REPRIS")&&x.trouve().startsWith("Électricité hors chauffage")));
        var avec=AlignementModele.aligner(c,ONGLETS,Set.of(),List.of(new AlignementModele.Libelle("ENERGIE","A12","Électricité hors chauffage")),new ArrayList<>());
        memesDonnees(avec,"ENERGIE");
        assertTrue(rapport(avec,"ENERGIE").ecarts().stream().noneMatch(x->x.type().equals("NON_REPRIS")));
    }

    @Test void tableauTropLongRefuse(){
        var c=classeur();
        var b=new ArrayList<>(insererLignes(c.get("BATIMENTS"),5,1));
        for(int i=0;i<10;i++) b.add(new LecteurBilan.Cellule("A"+(11+i),"Bâtiment "+i,false));
        for(int i=0;i<10;i++) b.add(new LecteurBilan.Cellule("H"+(11+i),n("100"),false));
        c.put("BATIMENTS",b);
        var erreurs=new ArrayList<String>();
        AlignementModele.aligner(c,ONGLETS,Set.of(),List.of(),erreurs);
        assertTrue(erreurs.stream().anyMatch(e->e.startsWith("BATIMENTS")&&e.contains("à saisir à la main")),erreurs.toString());
    }

    @Test void ongletAbsentSignale(){
        var c=classeur(); c.remove("DECHETS");
        var r=AlignementModele.aligner(c,ONGLETS,Set.of(),List.of(),new ArrayList<>());
        assertEquals("ABSENT",rapport(r,"DECHETS").statut());
    }

    /** Lecture complète d'un classeur XLSX fictif dont un onglet est décalé et un autre renommé. */
    @Test void lecteurRecaleUnClasseurDeforme() throws Exception {
        var c=classeur();
        c.put("ENERGIE",insererLignes(c.get("ENERGIE"),3,2));
        c.put("Bâtiments et immobilier",c.remove("BATIMENTS"));
        byte[] xlsx;
        try(var wb=new XSSFWorkbook();var out=new ByteArrayOutputStream()){
            var accueil=wb.createSheet("ACCUEIL");
            Object[][] lignes={{"Année",2024},{"Nom établissement","Établissement fictif"},{"Nombre de salariés",12},{"Nombre d'étudiants",123}};
            int i=0;
            for(Object[] l:lignes){var r=accueil.createRow(i++);r.createCell(1).setCellValue((String)l[0]);
                if(l[1] instanceof Integer x)r.createCell(2).setCellValue(x);else r.createCell(2).setCellValue((String)l[1]);}
            for(String s:LecteurBilan.SECTEURS){var r=accueil.createRow(i++);r.createCell(1).setCellValue(s);r.createCell(2).setCellValue(0);}
            var t=accueil.createRow(i);t.createCell(1).setCellValue("Bilan carbone totale");t.createCell(2).setCellValue(0);
            wb.createSheet("FACTEURS EMISSION").createRow(0).createCell(0).setCellValue("Données de test");
            for(var e:c.entrySet()){
                var s=wb.createSheet(e.getKey());
                for(var x:e.getValue()){
                    var ref=new org.apache.poi.ss.util.CellReference(x.adresse());
                    var row=s.getRow(ref.getRow())==null?s.createRow(ref.getRow()):s.getRow(ref.getRow());
                    var cell=row.createCell(ref.getCol());
                    if(x.valeur() instanceof BigDecimal n)cell.setCellValue(n.doubleValue());else cell.setCellValue(String.valueOf(x.valeur()));
                }
            }
            wb.write(out); xlsx=out.toByteArray();
        }
        var b=new LecteurBilan().lire(xlsx);
        assertEquals(List.of(),b.erreurs());
        assertTrue(b.correspondancesAVerifier());
        var energie=new HashMap<String,Object>();
        b.postes().stream().filter(p->p.nom().equals("ENERGIE")).findFirst().orElseThrow().cellules().forEach(x->energie.put(x.adresse(),x.valeur()));
        assertEquals(0,n("1200").compareTo((BigDecimal)energie.get("D12")));
        assertTrue(b.postes().stream().anyMatch(p->p.nom().equals("BATIMENTS")));
        assertTrue(b.avertissements().stream().noneMatch(a->a.contains("Feuille supplémentaire")));
    }
}
