package tcucl.back_tcucl.unitaire;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.*;
import tcucl.back_tcucl.entity.onglet.AutreImmobilisationOnglet;
import tcucl.back_tcucl.entity.onglet.batiment.*;
import tcucl.back_tcucl.entity.onglet.batiment.enums.*;
import tcucl.back_tcucl.entity.onglet.emissionFugitive.*;
import tcucl.back_tcucl.entity.onglet.emissionFugitive.enums.*;
import tcucl.back_tcucl.entity.onglet.mobInternationale.*;
import tcucl.back_tcucl.entity.onglet.mobInternationale.enums.*;
import tcucl.back_tcucl.entity.onglet.numerique.*;
import tcucl.back_tcucl.entity.onglet.parkingVoirie.*;
import tcucl.back_tcucl.entity.onglet.parkingVoirie.enums.*;
import static org.assertj.core.api.Assertions.assertThat;

class ValidationMetierLot2Test {
    static ValidatorFactory factory;
    static Validator validator;
    @BeforeAll static void ouvrir() { factory = Validation.buildDefaultValidatorFactory(); validator = factory.getValidator(); }
    @AfterAll static void fermer() { factory.close(); }
    void invalide(Object objet, String propriete) {
        assertThat(validator.validate(objet)).anyMatch(v -> v.getPropertyPath().toString().equals(propriete));
    }
    void valide(Object objet) { assertThat(validator.validate(objet)).isEmpty(); }

    @Test void acvRefuseLesTypesReelsMemeDeCodeZero() {
        var b = new BatimentExistantOuNeufConstruit();
        b.setAcvBatimentRealisee(true);
        b.setTypeBatiment(EnumBatiment_TypeBatiment.BUREAUX);
        b.setTypeStructure(EnumBatiment_TypeStructure.BETON);
        invalide(b, "typeBatimentVideSiAcv");
        invalide(b, "typeStructureVideSiAcv");
        b.setTypeBatiment(EnumBatiment_TypeBatiment.NA);
        b.setTypeStructure(EnumBatiment_TypeStructure.NA);
        valide(b);
        b.setAcvBatimentRealisee(false);
        b.setEmissionsGesReellesTCO2(5f);
        invalide(b, "emissionVideSiPasAcv");
    }

    @Test void mobilierAccepteUnPoidsAbsentMaisRefuseUnPoidsIncompatible() {
        var m = new MobilierElectromenager();
        m.setMobilier(EnumBatiment_Mobilier.ASPIRATEUR_CLASSIQUE);
        valide(m);
        m.setPoidsDuProduit(4f);
        invalide(m, "poidsProduitValide");
    }

    @Test void trainInterditPourDestinationNonAccessible() {
        var voyage = new Voyage();
        invalide(voyage, "trainExistForThisDestination");
        voyage.setPays(EnumMobInternationale_Pays.CANADA);
        valide(voyage);
        voyage.setFormationContinueTrain(2);
        invalide(voyage, "trainExistForThisDestination");
        voyage.setPays(EnumMobInternationale_Pays.BELGIQUE);
        valide(voyage);
    }

    @Test void parkingRefuseLesDonneesContradictoires() {
        var p = new ParkingVoirie();
        p.setEmissionsGesConnues(true);
        p.setType(EnumParkingVoirie_Type.PARKING);
        invalide(p, "typesAbsentSiEmissionsConnu");
        p.setType(EnumParkingVoirie_Type.NA);
        p.setTypeStructure(EnumParkingVoirie_TypeStructure.NA);
        valide(p);
        p.setEmissionsGesConnues(false);
        p.setEmissionsGesReelles(2f);
        invalide(p, "emissionsVideSiInconnu");
        p.setEmissionsGesReelles(0f);
        valide(p);
    }

    @Test void tauxFuiteEtTypeMachineSontCoherents() {
        var m = new MachineEmissionFugitive();
        m.setTauxDeFuiteConnu(true);
        m.setTypeMachine(EnumEmissionFugitive_TypeMachine.ARMOIRE);
        invalide(m, "typeMachineVideSiTauxConnu");
        m.setTypeMachine(EnumEmissionFugitive_TypeMachine.NA);
        m.setTauxDeFuite(101f);
        invalide(m, "tauxDeFuiteDansIntervalle");
        m.setTauxDeFuite(100f);
        valide(m);
        m.setTauxDeFuiteConnu(false);
        invalide(m, "typeMachineRenseigneSiTauxInconnu");
    }

    @Test void methodeNumeriqueDetailleeAccepteLesTraficEtSimplifieeLesRefuse() {
        var n = new NumeriqueOnglet();
        valide(n);
        n.setTraficCloudUtilisateur(20f);
        valide(n);
        n.setUseMethodSimplifiee(true);
        invalide(n, "useMethodSimplifieeValid");
        n.setTraficCloudUtilisateur(0f);
        valide(n);
        n.setPartTraficFranceEtranger(1.1f);
        invalide(n, "partTraficFranceEtrangerValid");
        n.setPartTraficFranceEtranger(null);
        valide(n);
    }

    @Test void autreImmobilisationRefuseUneEmissionReelleSiInconnue() {
        var a = new AutreImmobilisationOnglet();
        a.setMoteurElectrique_IsEmissionConnue(false);
        a.setMoteurElectrique_EmissionReelle(3f);
        invalide(a, "moteurElectriqueEmissionValid");
        a.setMoteurElectrique_EmissionReelle(0f);
        valide(a);
    }
}
