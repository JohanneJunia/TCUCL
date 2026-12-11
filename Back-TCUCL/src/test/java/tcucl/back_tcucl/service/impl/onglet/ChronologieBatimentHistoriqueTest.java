package tcucl.back_tcucl.service.impl.onglet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmissionParametre;
import tcucl.back_tcucl.entity.onglet.batiment.*;
import tcucl.back_tcucl.entity.onglet.batiment.enums.*;
import tcucl.back_tcucl.manager.BatimentImmobilisationMobilierOngletManager;
import tcucl.back_tcucl.service.FacteurEmissionService;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Tests indépendants des suites de régression déjà présentes sur la branche. */
class ChronologieBatimentHistoriqueTest {
    private FacteurEmissionService facteurs;
    private BatimentImmobilisationMobilierOnglet onglet;
    private BatimentImmobilisationMobilierOngletServiceImpl service;

    @BeforeEach
    void initialiser() {
        var manager=mock(BatimentImmobilisationMobilierOngletManager.class);
        facteurs=mock(FacteurEmissionService.class);
        onglet=mock(BatimentImmobilisationMobilierOnglet.class);
        var annee=mock(Annee.class);
        when(annee.getAnneeValeur()).thenReturn(2025);
        when(onglet.getAnnee()).thenReturn(annee);
        when(manager.getBatimentImmobilisationMobilierOngletById(1L)).thenReturn(onglet);
        service=new BatimentImmobilisationMobilierOngletServiceImpl(manager,facteurs);
    }

    @Test
    void renovationFutureExclueMaisRenovationDe2025Comptabilisee() {
        var b=mock(BatimentExistantOuNeufConstruit.class);
        when(b.getId()).thenReturn(1L);
        when(b.getAcvBatimentRealisee()).thenReturn(false);
        when(b.getTypeBatiment()).thenReturn(EnumBatiment_TypeBatiment.BUREAUX);
        when(b.getTypeStructure()).thenReturn(EnumBatiment_TypeStructure.values()[0]);
        when(b.getSurfaceEnM2()).thenReturn(1000f);
        when(b.getDateConstruction()).thenReturn(LocalDate.of(1930,1,1));
        when(b.getDateDerniereGrosseRenovation()).thenReturn(LocalDate.of(2026,1,1));
        when(onglet.getBatimentExistantOuNeufConstruits()).thenReturn(List.of(b));
        var fe=new FacteurEmission();
        fe.setFacteurEmission(100f);
        when(facteurs.findByCategorieAndType(eq(2025),eq(FacteurEmissionParametre.BATIMENTS_BUREAUX),anyString())).thenReturn(fe);
        assertEquals(0f,service.getBatimentImmobilisationMobilierResult(1L).getTotalPosteBatiment(),1e-4);
        verifyNoInteractions(facteurs);
        when(b.getDateDerniereGrosseRenovation()).thenReturn(LocalDate.of(2025,1,1));
        assertEquals(2f,service.getBatimentImmobilisationMobilierResult(1L).getTotalPosteBatiment(),1e-4);
    }

    @Test
    void entretienFuturExcluMaisEntretienDe2024Comptabilise() {
        var e=mock(EntretienCourant.class);
        when(e.getId()).thenReturn(1L);
        when(e.getDateTravaux()).thenReturn(LocalDate.of(2026,1,1));
        when(e.getDureeAmortissement()).thenReturn(5);
        when(e.getSurfaceConcernee()).thenReturn(1000f);
        when(e.getTypeBatiment()).thenReturn(EnumBatiment_TypeBatiment.ENSEIGNEMENT);
        when(e.getTypeTravaux()).thenReturn(EnumBatiment_TypeTravaux.CHAUFFAGE_VENTILATION_CLIMATISATION);
        when(onglet.getEntretienCourants()).thenReturn(List.of(e));
        var fe=new FacteurEmission();
        fe.setFacteurEmission(100f);
        when(facteurs.findByCategorieAndType(eq(2025),eq(FacteurEmissionParametre.ENTRETIEN_ENSEIGNEMENT),anyString())).thenReturn(fe);
        assertEquals(0f,service.getBatimentImmobilisationMobilierResult(1L).getTotalPosteEntretien(),1e-4);
        verifyNoInteractions(facteurs);
        when(e.getDateTravaux()).thenReturn(LocalDate.of(2024,1,1));
        assertEquals(20f,service.getBatimentImmobilisationMobilierResult(1L).getTotalPosteEntretien(),1e-4);
    }
}
