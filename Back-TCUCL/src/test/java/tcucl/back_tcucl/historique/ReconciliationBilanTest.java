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
        assertEquals(27.108f,s.getDechetScopeAjuste());
        assertEquals(3386.983f,s.getTotalScopeAjuste(),0.001);
        assertEquals(24.608f,h.getDechet());
        assertNull(s.getBilanCarboneTotalScope());
        assertEquals(9772f,s.getSurfaceTotaleBatiments());
        assertEquals(346.6,s.getBilanCarboneTotalParM2(),0.01);
        assertEquals(503.991f,s.getConsoEnergieFinaleParM2());
        // Un poste historique incohérent ne doit pas être forcé.
        h.setDechet(20f);
        var autre=ReconciliationBilan.projeter(d);
        ReconciliationBilan.completerProjection(d,autre,h);
        assertNull(autre.getTotalScopeAjuste());
    }
    @Test void refuseAjustementSiUnAutreSecteurChangeEtNeReutilisePasSurfaceRecalculee(){
        var h=bilan(425.738f,715f,24.608f);var r=bilan(400f,0f,27.108f);
        h.setDechet(24.608f);h.setBilanCarboneTotalScope(24.608f);
        h.setSurfaceTotaleBatiments(9772f);
        var d=ReconciliationBilan.valider(ReconciliationBilan.proposer(h,r),Set.of("DECHETS","ENERGIE","BATIMENTS"),4511,"admin","date","motif");
        var s=ReconciliationBilan.projeter(d);
        ReconciliationBilan.completerProjection(d,s,h);
        assertNull(s.getTotalScopeAjuste());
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
}
