package tcucl.back_tcucl.service.impl.onglet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmissionParametre;
import tcucl.back_tcucl.entity.onglet.MobiliteDomicileTravailOnglet;
import tcucl.back_tcucl.manager.MobiliteDomicileTravailOngletManager;
import tcucl.back_tcucl.service.FacteurEmissionService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MobiliteDomicileTravailCalculTest {

    private final Annee annee = new Annee(2026);
    private final MobiliteDomicileTravailOnglet onglet = annee.getMobiliteDomicileTravailOnglet();
    private final MobiliteDomicileTravailOngletManager manager = mock(MobiliteDomicileTravailOngletManager.class);
    private final FacteurEmissionService facteurs = mock(FacteurEmissionService.class);
    private final MobiliteDomicileTravailOngletServiceImpl service =
            new MobiliteDomicileTravailOngletServiceImpl(manager, facteurs);

    @BeforeEach
    void preparerOngletEtFacteurs() {
        annee.getGeneralOnglet().setNbSalarie(10);
        annee.getGeneralOnglet().setNbEtudiant(20);
        when(manager.getMobiliteDomicileTravailOngletById(1L)).thenReturn(onglet);
        when(facteurs.findByCategorieAndType(
                eq(2026), eq(FacteurEmissionParametre.MOBILITE_DOMICILE_TRAVAIL), anyString()))
                .thenAnswer(invocation -> {
                    var facteur = new FacteurEmission();
                    facteur.setFacteurEmission(switch ((String) invocation.getArgument(2)) {
                        case FacteurEmissionParametre.MOBILITE_DOMICILE_TRAVAIL_.VOITURE_THERMIQUE -> 0.2f;
                        case FacteurEmissionParametre.MOBILITE_DOMICILE_TRAVAIL_.BUS -> 0.1f;
                        default -> 0f;
                    });
                    return facteur;
                });
    }

    @Test
    void calculeLesEmissionsEtDistancesPourChaquePopulation() {
        onglet.setVoitureThermiqueSalarieKm(1_000);
        onglet.setBusEtudiantKm(2_000);
        onglet.setNbJoursDeplacementSalarie(10);
        onglet.setNbJoursDeplacementEtudiant(20);

        var resultat = service.getMobiliteDomicileTravailResultat(1L);

        assertThat(resultat.getTotalSalaries()).isCloseTo(0.2f, within(0.0001f));
        assertThat(resultat.getTotalEtudiants()).isCloseTo(0.2f, within(0.0001f));
        assertThat(resultat.getTotalPosteMobiliteFrance()).isCloseTo(0.4f, within(0.0001f));
        assertThat(resultat.getDistanceDomicileTravailMoyenneSalaries()).isCloseTo(5f, within(0.0001f));
        assertThat(resultat.getDistanceDomicileTravailMoyenneEtudiants()).isCloseTo(2.5f, within(0.0001f));
    }

    @Test
    void uneSaisieSansDeplacementRetourneDesIndicateursNuls() {
        var resultat = service.getMobiliteDomicileTravailResultat(1L);

        assertThat(resultat.getTotalPosteMobiliteFrance()).isZero();
        assertThat(resultat.getPartModaleVoitureThermiqueSalaries()).isZero();
        assertThat(resultat.getPartModaleVoitureThermiqueEtudiants()).isZero();
        assertThat(resultat.getDistanceDomicileTravailMoyenneSalaries()).isZero();
        assertThat(resultat.getDistanceDomicileTravailMoyenneEtudiants()).isZero();
    }
}
