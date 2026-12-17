package tcucl.back_tcucl.historique;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;
import static org.junit.jupiter.api.Assertions.*;

class ReconciliationScopesTest {
    static JsonNode archive(Map<String,Integer> valeurs) {
        var json=new ObjectMapper(); var a=json.createObjectNode(); var s=a.putObject("secteurs");
        for(String k:List.of("Emissions fugitives","Energie","Déplacements domicile - travail","Autres déplacements France",
            "Déplacements internationaux","Bâtiments, mobilier et parkings","Numérique","Autres immobilisations","Achats","Déchets"))
            s.put(k,valeurs.getOrDefault(k,0));
        a.put("total",valeurs.values().stream().mapToInt(Integer::intValue).sum());return a;
    }
    static DetailsSyntheseHistorique details(Map<String,Integer> champs) {
        var m=new HashMap<String,BigDecimal>(); champs.forEach((k,v)->m.put(k,BigDecimal.valueOf(v)));
        return new DetailsSyntheseHistorique(m,List.of());
    }
    static ReconciliationScopes.Hypothese unique(ReconciliationScopes.Proposition p) {
        assertEquals(1,p.hypotheses().size(),p.toString());return p.hypotheses().get(0);
    }
    @Test void dechetsAbsents() {
        var p=ReconciliationScopes.proposer(archive(Map.of("Déchets",25)),details(Map.of("bilanCarboneTotalScope",0)));
        var h=unique(p);assertNull(h.affectations().get(0).avant());assertEquals(BigDecimal.valueOf(25),h.totalApres());
        var dto=new SyntheseEGESResultatDto();
        var decision=ReconciliationScopes.activer(p,h.id(),"motif","admin","date");
        ReconciliationScopes.appliquer(dto,p,decision);assertEquals(25f,dto.getDechet());assertEquals(25f,dto.getBilanCarboneTotalScope());
        assertNull(ReconciliationScopes.active(List.of(decision,ReconciliationScopes.annuler(decision,"retour","admin","date"))));
    }
    @Test void ecartPartielEtPlusieursSecteurs() {
        var p=ReconciliationScopes.proposer(archive(Map.of("Déchets",25,"Déplacements domicile - travail",40)),
            details(Map.of("bilanCarboneTotalScope",10,"dechet",10)));
        var h=unique(p);assertEquals(2,h.affectations().size());assertEquals(BigDecimal.valueOf(55),h.variation());
        assertEquals(BigDecimal.valueOf(65),h.totalApres());
    }
    @Test void excesEtTransfertSansEcartTotal() {
        var exces=ReconciliationScopes.proposer(archive(Map.of("Déchets",25)),details(Map.of("bilanCarboneTotalScope",50,"dechet",50)));
        assertEquals("EXCES_POTENTIEL",unique(exces).type());assertEquals(BigDecimal.valueOf(-25),unique(exces).variation());
        var transfert=ReconciliationScopes.proposer(archive(Map.of("Déchets",25,"Déplacements domicile - travail",40)),
            details(Map.of("bilanCarboneTotalScope",65,"dechet",0,"deplacementDomicileTravail",65)));
        assertEquals("TRANSFERT_OU_COMPENSATION",unique(transfert).type());assertEquals(0,unique(transfert).variation().signum());
    }
    @Test void ambiguiteEtRefus() {
        var p=ReconciliationScopes.proposer(archive(Map.of("Numérique",25,"Achats",25)),
            details(Map.of("bilanCarboneTotalScope",25,"achatProduitOuService",25,"immobilisationBien",0)));
        assertTrue(p.hypotheses().size()>=2);assertThrows(IllegalArgumentException.class,
            ()->ReconciliationScopes.activer(p,"invente","motif","admin","date"));
        assertNull(ReconciliationScopes.active(List.of(ReconciliationScopes.refuser(p,p.hypotheses().get(0).id(),"doute","admin","date"))));
    }
    @Test void energieEtTotauxIncoherentsPasDeCorrectionArbitraire() {
        var p=ReconciliationScopes.proposer(archive(Map.of("Energie",100)),details(Map.of("bilanCarboneTotalScope",0)));
        assertFalse(p.isEligible());assertFalse(p.diagnostics().isEmpty());
        assertFalse(ReconciliationScopes.proposer(archive(Map.of("Déchets",25)),details(Map.of("bilanCarboneTotalScope",1))).isEligible());
    }
    @Test void cumuleDeuxSecteursDansUnMemePostePartage() {
        var p=ReconciliationScopes.proposer(archive(Map.of("Numérique",25,"Bâtiments, mobilier et parkings",30)),
            details(Map.of("bilanCarboneTotalScope",0,"immobilisationBien",0)));
        var h=unique(p);assertEquals("OMISSIONS_MULTIPLES",h.type());
        assertEquals(1,h.affectations().size());assertEquals(BigDecimal.valueOf(55),h.affectations().get(0).apres());
        assertTrue(h.affectations().get(0).secteur().contains("Numérique"));
    }
    @Test void journalV2Compatible() throws Exception {
        var p=ReconciliationScopes.proposer(archive(Map.of("Déplacements internationaux",5,"Energie",10)),
            details(Map.of("bilanCarboneTotalScope",10,"deplacementProfessionnel",10)));
        var journal = SyntheseAvecHistorique.lireJournal(new ObjectMapper(),"""
            [{"action":"VALIDER","poste":"DEPLACEMENTS_PROFESSIONNELS","montant":5,"posteAvant":10,"posteApres":15,
              "totalAvant":10,"totalApres":15,"motif":"v2","auteur":"admin","date":"2026-01-01"}]
            """);
        var dto=new SyntheseEGESResultatDto();ReconciliationScopes.appliquer(dto,p,ReconciliationScopes.active(journal));
        assertEquals(15f,dto.getDeplacementProfessionnel());assertEquals(15f,dto.getBilanCarboneTotalScope());
    }
    private static org.apache.poi.ss.usermodel.Cell cellule(org.apache.poi.ss.usermodel.Sheet s,int r,int c){
        var row=s.getRow(r-1);if(row==null)row=s.createRow(r-1);
        return row.createCell(c-1);
    }
    private static org.apache.poi.xssf.usermodel.XSSFWorkbook modele(boolean omission){
        var w=new org.apache.poi.xssf.usermodel.XSSFWorkbook();
        var a=w.createSheet("ACCUEIL");var m=w.createSheet("MOB INTERNATIO");var fr=w.createSheet("AUTRE MOB FR");
        cellule(a,21,2).setCellValue("Déplacements internationaux");
        cellule(a,38,2).setCellValue("BILAN PAR SCOPE / POSTES");
        cellule(a,52,2).setCellValue("13. Déplacements professionnels");
        cellule(a,63,2).setCellValue("Bilan carbone totale");
        cellule(a,65,2).setCellValue("Emissions évitées");
        cellule(a,65,3).setCellValue("Tonne de CO2e par");
        cellule(m,128,8).setCellValue("FORM CONTINUE");
        cellule(m,131,3).setCellValue("Europe");cellule(m,132,3).setCellValue("Hors Europe");
        for(int r=131;r<=132;r++)for(int c=5;c<=8;c++)cellule(m,r,c).setCellValue(c==8?5:10);
        cellule(fr,16,4).setCellValue(20);
        cellule(a,21,3).setCellFormula("SUM('MOB INTERNATIO'!E131:H132)");
        cellule(a,52,3).setCellFormula("'AUTRE MOB FR'!D16+SUM('MOB INTERNATIO'!E131:"+(omission?"G":"H")+"132)");
        cellule(a,63,3).setCellFormula("SUM(C40:C62)");
        w.getCreationHelper().createFormulaEvaluator().evaluateAll();
        return w;
    }

    @Test void omissionPartielleProuveeParFormulesMalgreEmissionsEviteesIllisibles() throws Exception {
        try(var w=modele(true)){
            var d=DetailsSyntheseHistorique.lire(w,BigDecimal.valueOf(90));
            assertTrue(d.avertissements().stream().anyMatch(a->a.startsWith("Émissions évitées (hors bilan)")));
            var p=ReconciliationScopes.proposer(archive(Map.of("Déplacements internationaux",70,"Autres déplacements France",20)),d);
            var h=unique(p);assertEquals("OMISSION_FORMULE_VERIFIEE", h.type());
            assertEquals(10d,h.variation().doubleValue(),0.001);
            var dto=new SyntheseEGESResultatDto();d.appliquer(dto);
            ReconciliationScopes.appliquer(dto,p,ReconciliationScopes.activer(p,h.id(),"contrôle","admin","date"));
            assertEquals(90f,dto.getBilanCarboneTotalScope());
            assertEquals(90f,dto.getDeplacementProfessionnel());
            assertNull(dto.getEmissionEvitee());
            assertEquals(80d,d.valeurs().get("deplacementProfessionnel").doubleValue(),0.001);
        }
    }
    @Test void refuseOmmissionSiFormuleCompleteOuCacheIncoherent() throws Exception {
        try(var w=modele(false)){
            var d=DetailsSyntheseHistorique.lire(w,BigDecimal.valueOf(90));
            assertFalse(d.valeurs().containsKey(DetailsSyntheseHistorique.FORMATION_CONTINUE_OMISE));
        }
        try(var w=modele(true)){
            w.getSheet("MOB INTERNATIO").getRow(130).getCell(7).setCellValue(6);
            var d=DetailsSyntheseHistorique.lire(w,BigDecimal.valueOf(90));
            assertFalse(d.valeurs().containsKey(DetailsSyntheseHistorique.FORMATION_CONTINUE_OMISE));
        }
    }
    @Test void ancienBilanRelitClasseurPourValiderEtRejouerLaDecision() throws Exception {
        try(var w=modele(true);var out=new java.io.ByteArrayOutputStream()){
            w.write(out);
            var json=new ObjectMapper();
            var a=(com.fasterxml.jackson.databind.node.ObjectNode)archive(Map.of("Déplacements internationaux",70,"Autres déplacements France",20));
            a.put("salaries",10);a.put("etudiants",90);
            var ancien=details(Map.of("bilanCarboneTotalScope",80,"deplacementProfessionnel",80));
            a.set("details",json.valueToTree(ancien));
            var relu=SyntheseAvecHistorique.lireDetails(json,a,out.toByteArray());
            var p=ReconciliationScopes.proposer(a,relu);var h=unique(p);
            var d=ReconciliationScopes.activer(p,h.id(),"vérifié","admin","date");
            var dto=SyntheseAvecHistorique.projeterArchive(json,json.writeValueAsString(a),out.toByteArray(),json.writeValueAsString(List.of(d)));
            assertEquals(90f,dto.getBilanCarboneTotalScope());
            assertEquals(80d,ancien.valeurs().get("bilanCarboneTotalScope").doubleValue(),0.001);
        }
    }

    static ReconciliationScopes.LigneManuelle ligne(String secteur,ReconciliationScopes.Poste poste,String montant) {
        return new ReconciliationScopes.LigneManuelle(secteur,poste,new BigDecimal(montant));
    }
    static SyntheseEGESResultatDto historique(DetailsSyntheseHistorique d) { var dto=new SyntheseEGESResultatDto(); d.appliquer(dto); return dto; }
    @Test void repartitionManuellePartielleSurPlusieursOnglets() {
        // Secteurs 120 ; scopes 100 : 20 tCO₂e à expliquer, 15 retrouvés à la main (dont 2 lignes sur le même poste).
        var d=details(Map.of("bilanCarboneTotalScope",100,"emissionIndirecteConsoElec",60,"achatProduitOuService",40));
        var p=ReconciliationScopes.proposer(archive(Map.of("Energie",80,"Achats",40)),d);
        assertTrue(ReconciliationScopes.saisieManuellePossible(p));
        var decision=ReconciliationScopes.activerManuelle(p,d,List.of(
            ligne("Energie",ReconciliationScopes.Poste.ELECTRICITE,"10"),
            ligne("Achats",ReconciliationScopes.Poste.ACHATS,"3.5"),
            ligne("Energie",ReconciliationScopes.Poste.ELECTRICITE,"1.5")),"Factures retrouvées","admin","date");
        assertTrue(decision.hypotheseId().startsWith("MANUELLE-"));
        assertEquals(new BigDecimal("15.0"),decision.montant());
        assertEquals(new BigDecimal("71.5"),decision.affectations().get(2).apres());
        var dto=historique(d);
        ReconciliationScopes.appliquer(dto,p,decision);
        assertEquals(71.5f,dto.getEmissionIndirecteConsoElec());
        assertEquals(43.5f,dto.getAchatProduitOuService());
        assertEquals(115f,dto.getBilanCarboneTotalScope());
        assertTrue(dto.getNoteReconciliationScopes().contains("écart restant"));
        assertTrue(dto.getAvertissementsCalcul().stream().anyMatch(a->a.contains("restant de 5.00")),dto.getAvertissementsCalcul().toString());
        // Annulation : retour aux valeurs du classeur.
        assertNull(ReconciliationScopes.active(List.of(decision,ReconciliationScopes.annuler(decision,"retour","admin","date"))));
    }
    @Test void repartitionManuelleCompleteRetireLAvertissement() {
        var d=details(Map.of("bilanCarboneTotalScope",100,"dechet",100));
        var p=ReconciliationScopes.proposer(archive(Map.of("Déchets",100,"Energie",20)),d);
        var decision=ReconciliationScopes.activerManuelle(p,d,List.of(ligne("Energie",ReconciliationScopes.Poste.COMBUSTION,"20")),"m","a","d");
        var dto=historique(d);
        dto.ajouterAvertissementCalcul("Bilan historique : écart secteur/scopes de 20.00 tCO₂e dans le classeur source. Les deux totaux sont conservés.");
        ReconciliationScopes.appliquer(dto,p,decision);
        assertEquals(20f,dto.getEmissionDirecteCombustion());assertEquals(120f,dto.getBilanCarboneTotalScope());
        assertTrue(dto.getAvertissementsCalcul().stream().noneMatch(a->a.contains("secteur/scopes")),dto.getAvertissementsCalcul().toString());
    }
    @Test void repartitionManuelleRefuseLesSaisiesIncoherentes() {
        var d=details(Map.of("bilanCarboneTotalScope",100,"dechet",100));
        var p=ReconciliationScopes.proposer(archive(Map.of("Déchets",100,"Energie",20)),d);
        // Poste qui ne correspond pas à l'onglet, écart agrandi, montant nul, onglet inconnu.
        assertThrows(IllegalArgumentException.class,()->ReconciliationScopes.activerManuelle(p,d,List.of(ligne("Déchets",ReconciliationScopes.Poste.COMBUSTION,"5")),"m","a","d"));
        assertThrows(IllegalArgumentException.class,()->ReconciliationScopes.activerManuelle(p,d,List.of(ligne("Energie",ReconciliationScopes.Poste.COMBUSTION,"45")),"m","a","d"));
        // Dépasser l'écart reste possible s'il diminue (oubli également côté secteurs) : 25 pour 20 → reste -5.
        assertEquals(new BigDecimal("25"),ReconciliationScopes.activerManuelle(p,d,List.of(ligne("Energie",ReconciliationScopes.Poste.COMBUSTION,"25")),"m","a","d").montant());
        assertThrows(IllegalArgumentException.class,()->ReconciliationScopes.activerManuelle(p,d,List.of(ligne("Energie",ReconciliationScopes.Poste.COMBUSTION,"-5")),"m","a","d"));
        assertThrows(IllegalArgumentException.class,()->ReconciliationScopes.activerManuelle(p,d,List.of(ligne("Energie",ReconciliationScopes.Poste.COMBUSTION,"0")),"m","a","d"));
        assertThrows(IllegalArgumentException.class,()->ReconciliationScopes.activerManuelle(p,d,List.of(ligne("Fret",ReconciliationScopes.Poste.ACHATS,"5")),"m","a","d"));
        assertThrows(IllegalArgumentException.class,()->ReconciliationScopes.activerManuelle(p,d,List.of(),"m","a","d"));
        // Classeur différent de celui de la décision : la correction n'est pas appliquée.
        var decision=ReconciliationScopes.activerManuelle(p,d,List.of(ligne("Energie",ReconciliationScopes.Poste.COMBUSTION,"20")),"m","a","d");
        var autre=historique(details(Map.of("bilanCarboneTotalScope",100,"dechet",100,"emissionDirecteCombustion",7)));
        ReconciliationScopes.appliquer(autre,p,decision);
        assertEquals(7f,autre.getEmissionDirecteCombustion());
        assertTrue(autre.getAvertissementsCalcul().stream().anyMatch(a->a.contains("incompatible")));
    }
    @Test void repartitionManuelleImpossibleSansEcart() {
        var d=details(Map.of("bilanCarboneTotalScope",100,"dechet",100));
        var p=ReconciliationScopes.proposer(archive(Map.of("Déchets",100)),d);
        assertFalse(ReconciliationScopes.saisieManuellePossible(p));
        assertThrows(IllegalArgumentException.class,()->ReconciliationScopes.activerManuelle(p,d,List.of(ligne("Déchets",ReconciliationScopes.Poste.DECHETS,"1")),"m","a","d"));
    }
    @Test void ecartDUnAncienClasseurExpliqueLigneParLigne() {
        // Cas type des anciens classeurs (montants fictifs) : eau de l'onglet Énergie et autres immobilisations saisies à la main
        // absentes des scopes, flotte de véhicules comptée dans les scopes mais dans aucun secteur. Écart net : 22,5 - 2,5 = 20.
        var d=details(Map.of("bilanCarboneTotalScope",100,"achatProduitOuService",50,"immobilisationBien",40,"emissionDirecteMoteurThermique",10));
        var p=ReconciliationScopes.proposer(archive(Map.of("Energie",60,"Achats",40,"Autres immobilisations",20)),d);
        assertEquals(0,new BigDecimal("20").compareTo(p.ecart()));
        var decision=ReconciliationScopes.activerManuelle(p,d,List.of(
            ligne("Energie",ReconciliationScopes.Poste.ACHATS,"7.50"),
            ligne("Autres immobilisations",ReconciliationScopes.Poste.IMMOBILISATIONS,"15.00"),
            ligne("Autres déplacements France",ReconciliationScopes.Poste.MOTEUR_THERMIQUE,"-1.20"),
            ligne("Autres déplacements France",ReconciliationScopes.Poste.IMMOBILISATIONS,"-1.30")),"Analyse du classeur","admin","date");
        var dto=historique(d);
        ReconciliationScopes.appliquer(dto,p,decision);
        assertEquals(120f,dto.getBilanCarboneTotalScope(),0.001f);
        assertEquals(53.7f,dto.getImmobilisationBien(),0.001f);
        assertTrue(dto.getAvertissementsCalcul().stream().noneMatch(a->a.contains("secteur/scopes")));
    }
}
