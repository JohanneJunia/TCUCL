package tcucl.back_tcucl.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.transaction.annotation.Transactional;
import tcucl.back_tcucl.dto.TrajectoireDto;
import tcucl.back_tcucl.dto.TrajectoirePosteReglageDto;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmissionParametre;
import tcucl.back_tcucl.entity.onglet.energie.enums.EnumEnergie_UniteGaz;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@EnabledIfEnvironmentVariable(named = "TCUCL_TEST_JDBC_URL", matches = "jdbc:postgresql:.+")
class TrajectoireEtSuiviPostgresTest extends SupportParcoursPostgres {

    @Test
    @Transactional
    void i23_metAJourLaTrajectoireExistanteEtSupprimeLesReglagesRetires() {
        var entite = entites.saveAndFlush(nouvelleEntite(2094));
        Long id = entite.getId();
        trajectoires.upsert(id, new TrajectoireDto(id, 2094, 2095, 40f, true, List.of(
                new TrajectoirePosteReglageDto("energie", 55), new TrajectoirePosteReglageDto("dechets", 12))));
        relireDepuisPostgres();
        Long premierId = trajectoireRepository.findFirstByEntite_IdOrderByIdDesc(id).orElseThrow().getId();

        trajectoires.upsert(id, new TrajectoireDto(id, 2094, 2097, 30f, false, List.of(
                new TrajectoirePosteReglageDto("energie", 60))));
        relireDepuisPostgres();

        var resultat = trajectoireRepository.findFirstByEntite_IdOrderByIdDesc(id).orElseThrow();
        assertThat(resultat.getId()).isEqualTo(premierId);
        assertThat(resultat.getTargetYear()).isEqualTo(2097);
        assertThat(resultat.getTargetPercentage()).isEqualTo(30f);
        assertThat(resultat.getLockGlobal()).isFalse();
        assertThat(resultat.getPosteReductions()).containsExactlyEntriesOf(java.util.Map.of("energie", 60));
    }

    @Test
    @Transactional
    void i24_laPropagationGlobaleMetAJourDeuxEtablissementsSansCreerDeDoublon() {
        var premier = entites.saveAndFlush(nouvelleEntite(2094));
        var second = entites.saveAndFlush(nouvelleEntite(2094));
        trajectoires.upsert(premier.getId(), new TrajectoireDto(premier.getId(), 2094, 2097, 10f));
        trajectoires.upsert(0L, new TrajectoireDto(0L, 2094, 2097, 35f, true, List.of(
                new TrajectoirePosteReglageDto("energie", 65))));
        relireDepuisPostgres();

        trajectoires.propagateGlobalToAll();
        relireDepuisPostgres();
        long premierId = trajectoireRepository.findFirstByEntite_IdOrderByIdDesc(premier.getId()).orElseThrow().getId();
        long secondId = trajectoireRepository.findFirstByEntite_IdOrderByIdDesc(second.getId()).orElseThrow().getId();
        trajectoires.propagateGlobalToAll();
        relireDepuisPostgres();

        var relecture = trajectoireRepository.findAll().stream()
                .filter(t -> t.getEntite() != null && List.of(premier.getId(), second.getId()).contains(t.getEntite().getId()))
                .toList();
        assertThat(relecture).extracting(t -> t.getId()).containsExactlyInAnyOrder(premierId, secondId);
        assertThat(relecture).allSatisfy(t -> {
            assertThat(t.getTargetPercentage()).isEqualTo(35f);
            assertThat(t.getPosteReductions()).containsExactlyEntriesOf(java.util.Map.of("energie", 65));
        });
    }

    @Test
    @Transactional
    void i25_leSuiviProjetteLesValeursDuBilanDeReferenceEtDesReglagesPersistes() {
        var entite = nouvelleEntite(9984);
        var bilan = entite.getAnnees().get(0);
        bilan.getGeneralOnglet().setNbEtudiant(100);
        bilan.getEnergieOnglet().setConsoGaz(120f);
        bilan.getEnergieOnglet().setUniteGaz(EnumEnergie_UniteGaz.MWH_PCS);
        entites.saveAndFlush(entite);
        insererFacteur(9984, FacteurEmissionParametre.ENERGIE, FacteurEmissionParametre.ENERGIE_.GAZ,
                EnumEnergie_UniteGaz.MWH_PCS.getLibelle(), 100f);
        trajectoires.upsert(entite.getId(), new TrajectoireDto(entite.getId(), 9984, 9986, 25f, false,
                List.of(new TrajectoirePosteReglageDto("energie", 50))));
        relireDepuisPostgres();

        var resultat = suivi.loadForEntite(entite.getId()).getReal();
        assertThat(resultat.getYears()).containsExactly(9984, 9985, 9986);
        assertThat(resultat.getObjectif()).containsExactly(120f, 105f, 90f);
        int energie = resultat.getPostes().indexOf("Énergie");
        assertThat(energie).isNotNegative();
        assertThat(resultat.getPostesObjectifParAn().get(9985).get(energie)).isCloseTo(90f, within(0.001f));
        assertThat(resultat.getPostesObjectifParAn().get(9986).get(energie)).isCloseTo(60f, within(0.001f));
    }
}
