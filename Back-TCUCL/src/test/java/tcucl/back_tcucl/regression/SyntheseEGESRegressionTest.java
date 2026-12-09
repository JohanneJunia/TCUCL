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
    private final EnergieOngletService energie = mock(EnergieOngletService.class);
    private final DechetOngletService dechets = mock(DechetOngletService.class);
    private final SyntheseEGESServiceImpl service = new SyntheseEGESServiceImpl(
            annees, mock(EntiteService.class), general, energie, mock(AchatOngletService.class),
            mock(AutreImmobilisationOngletService.class), mock(AutreMobFrOngletService.class),
            mock(BatimentImmobilisationMobilierOngletService.class), dechets,
            mock(EmissionFugitiveOngletService.class), mock(MobiliteDomicileTravailOngletService.class),
            mock(MobInternationalOngletService.class), mock(NumeriqueOngletService.class),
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
    }
}
