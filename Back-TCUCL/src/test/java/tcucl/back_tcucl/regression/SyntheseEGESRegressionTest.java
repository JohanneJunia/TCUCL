package tcucl.back_tcucl.regression;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.ListIdDto;
import tcucl.back_tcucl.dto.onglet.dechet.DechetResultatDto;
import tcucl.back_tcucl.dto.onglet.energie.EnergieResultatDto;
import tcucl.back_tcucl.entity.onglet.GeneralOnglet;
import tcucl.back_tcucl.service.*;
import tcucl.back_tcucl.service.impl.SyntheseEGESServiceImpl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SyntheseEGESRegressionTest {
    private final AnneeService annees = mock(AnneeService.class);
    private final GeneralOngletService general = mock(GeneralOngletService.class);
    private final EntiteService entites = mock(EntiteService.class);
    private final MobInternationalOngletService mobilite = mock(MobInternationalOngletService.class);
    private final EnergieOngletService energie = mock(EnergieOngletService.class);
    private final DechetOngletService dechets = mock(DechetOngletService.class);
    private final SyntheseEGESServiceImpl service = new SyntheseEGESServiceImpl(
            annees, entites, general, energie, mock(AchatOngletService.class),
            mock(AutreImmobilisationOngletService.class), mock(AutreMobFrOngletService.class),
            mock(BatimentImmobilisationMobilierOngletService.class), dechets,
            mock(EmissionFugitiveOngletService.class), mock(MobiliteDomicileTravailOngletService.class),
            mobilite, mock(NumeriqueOngletService.class),
            mock(ParkingVoirieOngletService.class), mock(VehiculeOngletService.class));
    private final GeneralOnglet effectifs = new GeneralOnglet();
    private final EnergieResultatDto fluides = new EnergieResultatDto();

    @BeforeEach
    void preparerBilan() {
        var ids = new ListIdDto(11L, 12L, null, null, null, null, 13L,
                null, null, null, null, null, null);
        when(annees.getongletIdListForEntiteAndAnnee(1L, 2026)).thenReturn(ids);
        when(general.getGeneralOngletById(11L)).thenReturn(effectifs);
        effectifs.setNbEtudiant(80);
        effectifs.setNbSalarie(20);
        fluides.setTotalPosteFluides(12f);
        when(energie.getEnergieResultat(12L)).thenReturn(fluides);
        var resultatDechets = new DechetResultatDto();
        resultatDechets.setTotalProduit(3f);
        resultatDechets.setTotalEvite(2f);
        when(dechets.getDechetResultat(13L)).thenReturn(resultatDechets);
    }

    @Test
    void consolideLesPostesEtConvertitEnKilogrammesParUsager() {
        var resultat = service.getSyntheseEGESResultat(1L, 2026);

        assertEquals(100, resultat.getEffectifTotal().intValue());
        assertEquals(15f, resultat.getBilanCarboneTotalGlobal(), 0.001f);
        assertEquals(150f, resultat.getBilanCarboneTotalParUsager(), 0.001f);
        assertEquals(2f, resultat.getEmissionEvitee(), 0.001f);
    }

    @Test
    void conserveLeTotalAbsoluEnLAbsenceDUsagers() {
        effectifs.setNbEtudiant(0);
        effectifs.setNbSalarie(0);

        var resultat = service.getSyntheseEGESResultat(1L, 2026);

        assertEquals(15f, resultat.getBilanCarboneTotalGlobal(), 0.001f);
        assertNull(resultat.getBilanCarboneTotalParUsager());
    }

    @Test
    void unSousTotalNonFiniNeContaminePasLeTotal() {
        fluides.setTotalPosteFluides(Float.NaN);

        var resultat = service.getSyntheseEGESResultat(1L, 2026);

        assertEquals(3f, resultat.getBilanCarboneTotalGlobal(), 0.001f);
        assertEquals(30f, resultat.getBilanCarboneTotalParUsager(), 0.001f);
        assertFalse(resultat.isCalculComplet());
        assertTrue(resultat.getAvertissementsCalcul().stream().anyMatch(a -> a.contains("Valeur non finie")));
    }

    @Test
    void isolerUnPosteEnErreurSansPerdreLesDechets() {
        when(energie.getEnergieResultat(12L)).thenThrow(new IllegalStateException("détail technique"));
        var resultat = service.getSyntheseEGESResultat(1L, 2026);
        assertEquals(3f, resultat.getBilanCarboneTotalGlobal());
        assertFalse(resultat.isCalculComplet());
        assertTrue(resultat.getAvertissementsCalcul().stream().anyMatch(a -> a.startsWith("Énergie : Calcul")));
        assertTrue(resultat.getAvertissementsCalcul().stream().noneMatch(a -> a.contains("détail technique")));
        verify(energie, times(1)).getEnergieResultat(12L);
    }

    @Test
    void ratiosSansSurfaceSontIndisponiblesEtNonNuls(){
        fluides.setSurfaceTotaleBatiments(0f);
        fluides.setConsoEnergieFinaleParM2(0f);
        var resultat=service.getSyntheseEGESResultat(1L,2026);
        assertNull(resultat.getSurfaceTotaleBatiments());
        assertNull(resultat.getBilanCarboneTotalParM2());
        assertNull(resultat.getConsoEnergieFinaleParM2());
        assertEquals(15f,resultat.getBilanCarboneTotalGlobal());
    }

    @Test
    void neCalculeEnergieQuUneFois() {
        service.getSyntheseEGESResultat(1L, 2026);
        verify(energie, times(1)).getEnergieResultat(12L);
    }

    @Test
    void inclutLaFormationContinueDansLaSynthese() {
        when(annees.getongletIdListForEntiteAndAnnee(1L, 2026))
            .thenReturn(new ListIdDto(11L,12L,null,null,null,null,13L,null,null,14L,null,null,null));
        var resultatMob = new tcucl.back_tcucl.dto.onglet.mobInternational.MobInternationalResultatDto();
        resultatMob.setEmissionGesFormationContinueEurope(4f);
        resultatMob.setEmissionGesFormationContinueHorsEurope(6f);
        when(mobilite.getMobInternationalResultat(14L)).thenReturn(resultatMob);
        var resultat = service.getSyntheseEGESResultat(1L,2026);
        assertEquals(10f, resultat.getMobiliteInternationalGlobal());
        assertEquals(25f, resultat.getBilanCarboneTotalGlobal());
    }

    @Test
    void conserveLesAutresEntitesEtPropageLesAvertissements() {
        var a = new tcucl.back_tcucl.entity.Entite("École A", "EDUC_SUP"); a.setId(1L);
        var b = new tcucl.back_tcucl.entity.Entite("École B", "EDUC_SUP"); b.setId(2L);
        when(entites.getAllEntites()).thenReturn(java.util.List.of(a,b));
        var bon = new tcucl.back_tcucl.dto.SyntheseEGESResultatDto();
        bon.setBilanCarboneTotalGlobal(12f);
        var resultat = service.consolider(2026, (id, annee) -> {
            if (id == 1L) throw new IllegalStateException("erreur");
            return bon;
        });
        assertEquals(12f, resultat.getBilanCarboneTotalConsolide());
        assertEquals(2, resultat.getNombreEntites());
        assertFalse(resultat.getTotalParPoste().isCalculComplet());
        assertTrue(resultat.getTotalParPoste().getAvertissementsCalcul().stream().anyMatch(a1 -> a1.startsWith("École A")));
    }

    @Test
    void additionneLesScopesDeLaSourceActiveDansUneVueMixte() {
        var a = new tcucl.back_tcucl.entity.Entite("École A", "EDUC_SUP"); a.setId(1L);
        var b = new tcucl.back_tcucl.entity.Entite("École B", "EDUC_SUP"); b.setId(2L);
        when(entites.getAllEntites()).thenReturn(java.util.List.of(a,b));
        // A : recalcul depuis les formulaires (scopes calculés). B : bilan réconcilié par secteur, déchets ajustés.
        var recalcul = new tcucl.back_tcucl.dto.SyntheseEGESResultatDto();
        recalcul.setBilanHistorique(true); recalcul.setBilanCarboneTotalGlobal(30f);
        recalcul.setDechet(10f); recalcul.setDeplacementProfessionnel(20f); recalcul.setBilanCarboneTotalScope(30f);
        var ref = new tcucl.back_tcucl.dto.SyntheseEGESResultatDto();
        ref.setDechet(5f); ref.setAchatProduitOuService(40f); ref.setBilanCarboneTotalScope(45f);
        var mixte = new tcucl.back_tcucl.dto.SyntheseEGESResultatDto();
        mixte.setBilanHistorique(true); mixte.setSourceBilan("RECONCILIE"); mixte.setBilanCarboneTotalGlobal(48f);
        mixte.setReferenceHistorique(ref); mixte.setDechetScopeAjuste(8f); mixte.setTotalScopeAjuste(48f);
        var resultat = service.consolider(2026, (id, annee) -> id == 1L ? recalcul : mixte).getTotalParPoste();
        assertEquals("CONSOLIDE_MIXTE", resultat.getSourceBilan());
        var scopes = resultat.getReferenceHistorique();
        assertNotNull(scopes);
        assertEquals(18f, scopes.getDechet());
        assertEquals(40f, scopes.getAchatProduitOuService());
        assertEquals(20f, scopes.getDeplacementProfessionnel());
        assertEquals(78f, scopes.getBilanCarboneTotalScope());
        assertNull(resultat.getDechet(), "les champs actifs du bilan mixte restent vides");
        assertTrue(resultat.getLimitesBilan().stream().anyMatch(l -> l.startsWith("Scopes consolidés indicatifs")));
    }
}
