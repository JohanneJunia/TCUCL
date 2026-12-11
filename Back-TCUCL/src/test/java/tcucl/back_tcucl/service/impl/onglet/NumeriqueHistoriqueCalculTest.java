package tcucl.back_tcucl.service.impl.onglet;

import java.util.List;
import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.entity.onglet.numerique.*;
import tcucl.back_tcucl.entity.onglet.numerique.enums.EnumNumerique_Equipement;
import tcucl.back_tcucl.manager.NumeriqueOngletManager;
import tcucl.back_tcucl.service.FacteurEmissionService;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NumeriqueHistoriqueCalculTest {
    private EquipementNumerique equipement(EnumNumerique_Equipement type,int nombre,long id) {
        var e=mock(EquipementNumerique.class);
        when(e.getId()).thenReturn(id);when(e.getEquipement()).thenReturn(type);
        when(e.getNombre()).thenReturn((double)nombre);when(e.getDureeAmortissement()).thenReturn(3);
        when(e.getEmissionsGesPrecisesConnues()).thenReturn(false);
        return e;
    }
    @Test void deuxLignesRecupereesReproduisentLEcartAvecUnitesDistinctes() {
        var manager=mock(NumeriqueOngletManager.class);var facteurs=mock(FacteurEmissionService.class);
        var o=mock(NumeriqueOnglet.class);var a=mock(Annee.class);when(a.getAnneeValeur()).thenReturn(2025);
        when(o.getAnnee()).thenReturn(a);when(manager.getNumeriqueOngletById(1L)).thenReturn(o);
        var tv=EnumNumerique_Equipement.TELEVISION_GRANDE_55_POUCES;
        var euros=EnumNumerique_Equipement.AUTRE_NUMERIQUE_EN_EUROS;
        var television=equipement(tv,1,1L);var achats=equipement(euros,7500,2L);
        when(o.getEquipementNumeriqueList()).thenReturn(List.of(television,achats));
        var f1=new FacteurEmission();f1.setFacteurEmission(500f);
        var f2=new FacteurEmission();f2.setFacteurEmission(.917f);
        when(facteurs.findByCategorieAndTypeAndUnite(2025,"NUMERIQUE",tv.getLibelle(),"kgCO2e/produit")).thenReturn(f1);
        when(facteurs.findByCategorieAndTypeAndUnite(2025,"NUMERIQUE",euros.getLibelle(),"kgCO2e/€")).thenReturn(f2);
        var r=new NumeriqueOngletServiceImpl(manager,facteurs).getNumeriqueResultat(1L);
        assertEquals(2.4591667,r.getEmpreinteCarboneEquipements(),0.00001);
        assertEquals(3.036008,r.getTotalNumerique(),0.00001);
        verify(facteurs,never()).findByCategorieAndType(anyInt(),anyString(),anyString());
    }
}
