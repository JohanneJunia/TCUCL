package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmissionParametre;
import tcucl.back_tcucl.manager.MobiliteDomicileTravailOngletManager;
import tcucl.back_tcucl.service.FacteurEmissionService;
import tcucl.back_tcucl.service.impl.onglet.MobiliteDomicileTravailOngletServiceImpl;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartsModalesDomicileTravailTest {
    @Test
    void chaquePartModaleUtiliseLesKilometresHybridesDeSaPopulation() {
        var annee = new Annee(2026);
        var onglet = annee.getMobiliteDomicileTravailOnglet();
        onglet.setVoitureThermiqueSalarieKm(10);
        onglet.setVoitureHybrideSalarieKm(50);
        onglet.setBusSalarieKm(40);
        onglet.setVoitureHybrideEtudiantKm(10);
        onglet.setBusEtudiantKm(90);
        var facteurs = mock(FacteurEmissionService.class);
        var facteur = new FacteurEmission();
        facteur.setFacteurEmission(0f);
        when(facteurs.findByCategorieAndType(
                eq(2026), eq(FacteurEmissionParametre.MOBILITE_DOMICILE_TRAVAIL), anyString()))
                .thenReturn(facteur);
        var manager = mock(MobiliteDomicileTravailOngletManager.class);
        when(manager.getMobiliteDomicileTravailOngletById(1L)).thenReturn(onglet);

        var resultat = new MobiliteDomicileTravailOngletServiceImpl(manager, facteurs)
                .getMobiliteDomicileTravailResultat(1L);

        assertThat(resultat.getPartModaleVoitureThermiqueEtudiants()).isCloseTo(10f, within(0.0001f));
        assertThat(resultat.getPartModaleVoitureThermiqueSalaries()).isCloseTo(60f, within(0.0001f));
    }
}
