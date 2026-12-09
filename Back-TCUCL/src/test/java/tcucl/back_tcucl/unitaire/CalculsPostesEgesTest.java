package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.entity.onglet.achat.enums.EnumAchatRestauration_Methode;
import tcucl.back_tcucl.entity.onglet.vehicule.Vehicule;
import tcucl.back_tcucl.entity.onglet.vehicule.enums.EnumVehicule_Type;
import tcucl.back_tcucl.manager.AchatOngletManager;
import tcucl.back_tcucl.manager.AutreImmobilisationOngletManager;
import tcucl.back_tcucl.manager.VehiculeOngletManager;
import tcucl.back_tcucl.service.FacteurEmissionService;
import tcucl.back_tcucl.service.impl.onglet.AchatOngletServiceImpl;
import tcucl.back_tcucl.service.impl.onglet.AutreImmobilisationOngletServiceImpl;
import tcucl.back_tcucl.service.impl.onglet.VehiculeOngletServiceImpl;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CalculsPostesEgesTest {

    @ParameterizedTest
    @CsvSource({"METHODE_RAPIDE, 0.2", "METHODE_INTERMEDIAIRE, 0.4", "METHODE_DETAILLE, 6.0"})
    void seuleLaMethodeActiveContribueAuTotalRestauration(EnumAchatRestauration_Methode methode, float attendu) {
        var onglet = new Annee(2026).getAchatOnglet();
        var restauration = onglet.getAchatRestauration();
        restauration.setMethodeCalcul(methode);
        restauration.setMethodeRapideNombrePersonnesServiesRegimeClassique(100);
        restauration.setNombreRepasServisRepasMoyen(200);
        restauration.setPoulet_Tonnes(3f);
        var manager = mock(AchatOngletManager.class);
        var facteurs = mock(FacteurEmissionService.class);
        when(manager.getAchatOngletById(1L)).thenReturn(onglet);
        var facteur = new FacteurEmission();
        facteur.setFacteurEmission(2f);
        when(facteurs.findByCategorieAndType(eq(2026), anyString(), anyString())).thenReturn(facteur);
        when(facteurs.findByCategorieAndTypeAndUnite(eq(2026), anyString(), anyString(), anyString()))
                .thenReturn(facteur);

        var resultat = new AchatOngletServiceImpl(manager, facteurs).getAchatResultat(1L);

        assertThat(resultat.getTotalPosteRestauration()).isCloseTo(attendu, within(0.0001f));
    }

    @Test
    void lesEmissionsParVehiculeSeRepartissentEntreFabricationElectriciteEtCarburant() {
        var onglet = new Annee(2026).getVehiculeOnglet();
        onglet.getVehiculeList().add(vehicule(1L, EnumVehicule_Type.VEHICULE_ELECTRIQUE, 2));
        onglet.getVehiculeList().add(vehicule(2L, EnumVehicule_Type.VEHICULE_THERMIQUE, 1));
        onglet.getVehiculeList().add(vehicule(3L, EnumVehicule_Type.VEHICULE_HYBRIDE, 1));
        var manager = mock(VehiculeOngletManager.class);
        when(manager.getVehiculeOngletById(1L)).thenReturn(onglet);

        var resultat = new VehiculeOngletServiceImpl(manager).getVehiculeResult(1L);

        assertThat(resultat.getEmissionGESVehicule()).hasSize(3);
        assertThat(resultat.getEmissionGESVehicule().get(1L)).isCloseTo(0.236f, within(0.0001f));
        assertThat(resultat.getEmissionGESVehicule().get(2L)).isCloseTo(0.218f, within(0.0001f));
        assertThat(resultat.getEmissionGESVehicule().get(3L)).isCloseTo(0.189f, within(0.0001f));
        assertThat(resultat.getTotalEmissionGESFabrication()).isCloseTo(0.269f, within(0.0001f));
        assertThat(resultat.getTotalEmissionGESElectrique()).isCloseTo(0.044f, within(0.0001f));
        assertThat(resultat.getTotalEmissionGESPetrole()).isCloseTo(0.330f, within(0.0001f));
        assertThat(resultat.getTotalEmissionGES()).isCloseTo(0.643f, within(0.0001f));
    }

    @Test
    void amortitLesEmissionsConnuesOuEstimeesAvecLaDureePropreAuMateriel() {
        var onglet = new Annee(2026).getAutreImmobilisationOnglet();
        onglet.setPanneaux_DureeDeVie(25);
        onglet.setOnduleur_DureeDeVie(25);
        onglet.setGroupesElectrogenes_IsEmissionConnue(true);
        onglet.setGroupesElectrogenes_EmissionReelle(2_000f);
        onglet.setGroupesElectrogenes_Nombre(3);
        onglet.setGroupesElectrogenes_DureeAmortissement(10);
        onglet.setMoteurElectrique_Nombre(2);
        onglet.setMoteurElectrique_PoidsDuProduit(500f);
        onglet.setMoteurElectrique_DureeAmortissement(5);
        onglet.setAutresMachinesKg_DureeAmortissement(1);
        onglet.setAutresMachinesEur_DureeAmortissement(1);
        var manager = mock(AutreImmobilisationOngletManager.class);
        when(manager.getAutreImmobilisationOngletById(1L)).thenReturn(onglet);
        var facteurs = mock(FacteurEmissionService.class);
        var facteur = new FacteurEmission();
        facteur.setFacteurEmission(4f);
        when(facteurs.findByCategorieAndType(eq(2026), anyString(), anyString())).thenReturn(facteur);

        var resultat = new AutreImmobilisationOngletServiceImpl(manager, facteurs)
                .getAutreImmobilisationResultat(1L);

        assertThat(resultat.getGroupesElectrogenes()).isCloseTo(0.6f, within(0.0001f));
        assertThat(resultat.getMoteurElectrique()).isCloseTo(0.8f, within(0.0001f));
        assertThat(resultat.getTotalPosteBatiment()).isCloseTo(1.4f, within(0.0001f));
    }

    private Vehicule vehicule(long id, EnumVehicule_Type type, int nombre) {
        var vehicule = new Vehicule();
        vehicule.setId(id);
        vehicule.setTypeVehicule(type);
        vehicule.setNombreVehiculesIdentiques(nombre);
        vehicule.setNombreKilometresParVoitureMoyen(1_000f);
        return vehicule;
    }
}
