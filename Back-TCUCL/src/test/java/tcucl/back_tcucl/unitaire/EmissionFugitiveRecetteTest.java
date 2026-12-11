package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmissionParametre;
import tcucl.back_tcucl.entity.onglet.emissionFugitive.MachineEmissionFugitive;
import tcucl.back_tcucl.entity.onglet.emissionFugitive.enums.*;
import tcucl.back_tcucl.manager.EmissionFugitiveOngletManager;
import tcucl.back_tcucl.service.FacteurEmissionService;
import tcucl.back_tcucl.service.impl.onglet.EmissionFugitiveOngletServiceImpl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmissionFugitiveRecetteTest {
    @Test void ticket32_lePourcentageReelEtLeTauxTheoriqueNeSontPasConfondus() {
        var manager=mock(EmissionFugitiveOngletManager.class);
        var facteurs=mock(FacteurEmissionService.class);
        var onglet=new Annee(2025).getEmissionFugitiveOnglet();
        var connue=new MachineEmissionFugitive();
        connue.setId(1L);connue.setTypeFluide(EnumEmissionFugitive_TypeFluide.R410a);
        connue.setQuantiteFluideKg(10f);connue.setTauxDeFuiteConnu(true);connue.setTauxDeFuite(20f);
        var theorique=new MachineEmissionFugitive();
        theorique.setId(2L);theorique.setTypeFluide(EnumEmissionFugitive_TypeFluide.R410a);
        theorique.setQuantiteFluideKg(10f);theorique.setTauxDeFuiteConnu(false);
        theorique.setTypeMachine(EnumEmissionFugitive_TypeMachine.DRV);
        onglet.getMachinesEmissionFugitive().add(connue);onglet.getMachinesEmissionFugitive().add(theorique);
        when(manager.getEmissionFugitiveOngletById(1L)).thenReturn(onglet);
        var fe=new FacteurEmission();fe.setFacteurEmission(2000f); // facteur fictif de test, pas un référentiel réel
        var ratio=new FacteurEmission();ratio.setFacteurEmission(.06f);
        when(facteurs.findByCategorieAndType(2025,FacteurEmissionParametre.EMISSIONS_FUGITIVES,"R410a")).thenReturn(fe);
        when(facteurs.findByCategorieAndType(2025,FacteurEmissionParametre.EMISSIONS_FUGITIVES,"DRV")).thenReturn(ratio);
        var r=new EmissionFugitiveOngletServiceImpl(manager,facteurs).getEmissionFugitiveResult(1L);
        assertEquals(4f,r.getEmissionGESMachine().get(1L),.0001f);
        assertEquals(1.2f,r.getEmissionGESMachine().get(2L),.0001f);
        assertEquals(5.2f,r.getTotalEmissionGES(),.0001f);
    }
    @Test void s5_s9_lesLibellesDExcelSontReconnusParValeurEtNonAdresseMemoire() {
        assertEquals(EnumEmissionFugitive_TypeFluide.R407a,EnumEmissionFugitive_TypeFluide.fromLibelle(new String("R407a")));
        assertEquals(EnumEmissionFugitive_TypeMachine.DRV,EnumEmissionFugitive_TypeMachine.fromLibelle(new String("DRV")));
        assertThrows(IllegalArgumentException.class,()->EnumEmissionFugitive_TypeFluide.fromLibelle("inconnu"));
    }
}
