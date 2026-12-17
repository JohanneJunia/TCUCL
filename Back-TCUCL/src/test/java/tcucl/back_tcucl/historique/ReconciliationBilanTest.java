package tcucl.back_tcucl.historique;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class ReconciliationBilanTest {
    private SyntheseEGESResultatDto bilan(float energie,float international,float dechets){
        var s=new SyntheseEGESResultatDto();
        s.setEmissionFugitivesGlobal(0f);s.setEnergieGlobal(energie);
        s.setMobiliteDomicileTravailGlobal(800.45f);s.setAutreMobiliteFrGlobal(510.327f);
        s.setMobiliteInternationalGlobal(international);s.setBatimentParkingGlobal(867.432f);
        s.setNumeriqueGlobal(39.309f);s.setAutreImmobilisationGlobal(0f);s.setAchatGlobal(1.619f);
        s.setDechetGlobal(dechets);s.setEffectifTotal(4511);return s;
    }
    @Test void mixteConserveInternationalEtRemplaceDechetsSansAdditionnerDeuxFois(){
        var h=bilan(425.738f,715f,24.608f);var r=bilan(425.738f,0f,27.108f);
        var choix=ReconciliationBilan.proposer(h,r);
        var d=ReconciliationBilan.valider(choix,Set.of("DECHETS","ENERGIE"),4511,"admin","2026-12-10T12:00:00Z","Textile omis du total Excel");
        var s=ReconciliationBilan.projeter(d);
        assertEquals(715f,s.getMobiliteInternationalGlobal());
        assertEquals(27.108f,s.getDechetGlobal());
        assertEquals(3386.983f,s.getBilanCarboneTotalGlobal(),0.002);
        assertNull(s.getBilanCarboneTotalScope());assertNull(s.getSurfaceTotaleBatiments());
        assertTrue(s.isCalculComplet());assertTrue(s.isBilanHistorique());assertTrue(s.isBilanReconcilie());assertFalse(s.getLimitesBilan().isEmpty());
    }
    @Test void projectionAjusteDechetsEtSurfaceSansModifierArchive(){
        var h=bilan(425.738f,715f,24.608f);var r=bilan(425.738f,0f,27.108f);
        h.setDechet(24.608f);h.setDeplacementProfessionnel(3359.875f);
        h.setBilanCarboneTotalScope(3384.483f);h.setSurfaceTotaleBatiments(9772f);
        h.setConsoEnergieFinaleParM2(503.991f);
        var d=ReconciliationBilan.valider(ReconciliationBilan.proposer(h,r),Set.of("DECHETS"),4511,"admin","date","motif");
        var s=ReconciliationBilan.projeter(d);
        ReconciliationBilan.completerProjection(d,s,h);
        assertEquals(27.108f,s.getScopesAjustes().getDechet(),0.0001);
        assertEquals(3386.983f,s.getScopesAjustes().getBilanCarboneTotalScope(),0.001);
        assertEquals(3359.875f,s.getScopesAjustes().getDeplacementProfessionnel());
        assertNull(s.getDechetScopeAjuste(),"l'ancien ajustement limité aux déchets n'est plus utilisé");
        assertEquals(24.608f,h.getDechet());
        assertNull(s.getBilanCarboneTotalScope());
        assertEquals(9772f,s.getSurfaceTotaleBatiments());
        assertEquals(346.6,s.getBilanCarboneTotalParM2(),0.01);
        assertEquals(503.991f,s.getConsoEnergieFinaleParM2());
        // Un poste historique incohérent ne doit pas être forcé.
        h.setDechet(20f);
        var autre=ReconciliationBilan.projeter(d);
        ReconciliationBilan.completerProjection(d,autre,h);
        assertNull(autre.getScopesAjustes());
    }
    @Test void refuseUnPosteNegatifEtNeReutilisePasSurfaceRecalculee(){
        var h=bilan(425.738f,715f,24.608f);var r=bilan(400f,0f,27.108f);
        h.setDechet(24.608f);h.setBilanCarboneTotalScope(24.608f);
        h.setSurfaceTotaleBatiments(9772f);
        var d=ReconciliationBilan.valider(ReconciliationBilan.proposer(h,r),Set.of("DECHETS","ENERGIE","BATIMENTS"),4511,"admin","date","motif");
        var s=ReconciliationBilan.projeter(d);
        ReconciliationBilan.completerProjection(d,s,h);
        // Énergie recalculée plus basse sans ventilation d'énergie dans le classeur : poste négatif, aucun ajustement forcé.
        assertNull(s.getScopesAjustes());
        assertTrue(s.getLimitesBilan().stream().anyMatch(l->l.contains("deviendrait négatif")));
        assertNull(s.getSurfaceTotaleBatiments());
        assertNull(s.getBilanCarboneTotalParM2());
    }
    @Test void refuseSecteurIncompletOuInconnu(){
        var h=bilan(425.738f,715f,24.608f);var r=bilan(425.738f,0f,27.108f);
        r.ajouterAvertissementPoste("Déchets","facteur absent");
        var choix=ReconciliationBilan.proposer(h,r);
        for(String id:Set.of("INTERNATIONAL","DECHETS","INCONNU"))
            assertThrows(IllegalArgumentException.class,()->ReconciliationBilan.valider(choix,Set.of(id),4511,"admin","date","motif"));
        // Seul le poste averti est bloqué : l'énergie reste sélectionnable.
        assertTrue(choix.stream().anyMatch(c->c.id().equals("ENERGIE")&&c.eligible()));
    }
    @Test void lEligibiliteNeDependPasDuTexteDuMessage(){
        var h=bilan(425.738f,715f,24.608f);var r=bilan(425.738f,0f,27.108f);
        // Un message dont le texte commence par un nom de poste, mais émis hors poste, reste général.
        r.ajouterAvertissementCalcul("Déchets : message libre émis hors calcul");
        assertTrue(ReconciliationBilan.proposer(h,r).stream().noneMatch(ReconciliationBilan.Choix::eligible));
        // Un avertissement rattaché au poste Déchets, quel que soit son texte, ne bloque que les déchets.
        var r2=bilan(425.738f,0f,27.108f);
        r2.ajouterAvertissementPoste("Déchets","libellé reformulé sans préfixe reconnaissable");
        var choix=ReconciliationBilan.proposer(h,r2);
        assertFalse(choix.stream().filter(c->c.id().equals("DECHETS")).findFirst().orElseThrow().eligible());
        assertTrue(choix.stream().filter(c->c.id().equals("ENERGIE")).findFirst().orElseThrow().eligible());
        assertTrue(r2.getAvertissementsCalcul().contains("Déchets : libellé reformulé sans préfixe reconnaissable"));
    }
    @Test void avertissementGlobalBloqueLesPostes(){
        var h=bilan(425.738f,715f,24.608f);var r=bilan(425.738f,0f,27.108f);
        r.ajouterAvertissementPoste("Général","Effectif inconnu");
        assertTrue(ReconciliationBilan.proposer(h,r).stream().noneMatch(ReconciliationBilan.Choix::eligible));
    }
    @Test void lesSecteursRecalculesRemplacentLeurValeurDuClasseurDansLesScopes(){
        // Montants fictifs. Historique : scopes cohérents avec les secteurs (après réconciliation des scopes).
        var h=bilan(425.738f,715f,24.608f);
        h.setAutreMobiliteFrGlobal(8f);h.setNumeriqueGlobal(40f);
        h.setEmissionDirecteCombustion(300f);h.setEmissionIndirecteConsoElec(125.738f);
        h.setDeplacementProfessionnel(723f);h.setImmobilisationBien(907.432f);h.setDechet(24.608f);
        h.setDeplacementDomicileTravail(800.45f);h.setAchatProduitOuService(1.619f);
        h.setBilanCarboneTotalScope(2882.847f);
        var r=bilan(425.738f,715f,24.608f);
        r.setAutreMobiliteFrGlobal(15f);r.setNumeriqueGlobal(50f);
        var d=ReconciliationBilan.valider(ReconciliationBilan.proposer(h,r),Set.of("FRANCE","NUMERIQUE"),4511,"admin","date","motif");
        var s=ReconciliationBilan.projeter(d);
        // Recalcul : Autres déplacements France = 9 de déplacements + 3 de carburant (flotte) + 3 de fabrication.
        var ventilation=java.util.Map.of(
            "FRANCE",java.util.Map.of("deplacementProfessionnel",9f,"emissionDirecteMoteurThermique",3f,"immobilisationBien",3f),
            "NUMERIQUE",java.util.Map.of("immobilisationBien",50f));
        ReconciliationBilan.completerProjection(d,s,h,ventilation);
        var v=s.getScopesAjustes();
        assertNotNull(v,s.getLimitesBilan().toString());
        // France : les 8 du classeur (déplacements) sont retirés, les 15 recalculés ajoutés selon leur ventilation.
        assertEquals(723f-8f+9f,v.getDeplacementProfessionnel(),0.001);
        assertEquals(3f,v.getEmissionDirecteMoteurThermique(),0.001);
        // Numérique : 40 → 50 ; plus la fabrication des véhicules recalculée.
        assertEquals(907.432f+3f+10f,v.getImmobilisationBien(),0.001);
        assertEquals(h.getBilanCarboneTotalScope()+17f,v.getBilanCarboneTotalScope(),0.01);
        assertEquals(s.getBilanCarboneTotalGlobal(),v.getBilanCarboneTotalScope(),0.01,"scopes et secteurs concordent");
        assertEquals(723f,h.getDeplacementProfessionnel(),"la référence historique reste intacte");
        assertTrue(s.getLimitesBilan().stream().anyMatch(l->l.startsWith("Scopes ajustés aux secteurs recalculés")));
    }
    @Test void laFlotteDuClasseurEstRetireeDuPosteMoteurThermique(){
        // Classeur où « Autres déplacements France » inclut la flotte : 10 dont 4 de carburant (poste moteur thermique).
        var h=bilan(0f,0f,0f);
        h.setAutreMobiliteFrGlobal(10f);h.setMobiliteDomicileTravailGlobal(0f);h.setBatimentParkingGlobal(0f);h.setNumeriqueGlobal(0f);h.setAchatGlobal(0f);
        h.setDeplacementProfessionnel(6f);h.setEmissionDirecteMoteurThermique(4f);h.setBilanCarboneTotalScope(10f);
        var r=bilan(0f,0f,0f);
        r.setAutreMobiliteFrGlobal(12f);r.setMobiliteDomicileTravailGlobal(0f);r.setBatimentParkingGlobal(0f);r.setNumeriqueGlobal(0f);r.setAchatGlobal(0f);
        var d=ReconciliationBilan.valider(ReconciliationBilan.proposer(h,r),Set.of("FRANCE"),4511,"admin","date","motif");
        var s=ReconciliationBilan.projeter(d);
        ReconciliationBilan.completerProjection(d,s,h,java.util.Map.of("FRANCE",java.util.Map.of("deplacementProfessionnel",7f,"emissionDirecteMoteurThermique",5f)));
        var v=s.getScopesAjustes();
        assertEquals(7f,v.getDeplacementProfessionnel(),0.001);
        assertEquals(5f,v.getEmissionDirecteMoteurThermique(),0.001);
        assertEquals(12f,v.getBilanCarboneTotalScope(),0.001);
    }
}
