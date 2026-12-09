package tcucl.back_tcucl.regression;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmissionParametre;
import tcucl.back_tcucl.entity.onglet.energie.enums.EnumEnergie_UniteGaz;
import tcucl.back_tcucl.manager.EnergieOngletManager;
import tcucl.back_tcucl.service.FacteurEmissionService;
import tcucl.back_tcucl.service.impl.onglet.EnergieOngletServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class EnergieHistoriqueTest {

    @Test
    void laMemeConsommationUtiliseLeFacteurDeChaqueAnnee() {
        var manager = mock(EnergieOngletManager.class);
        var facteurs = mock(FacteurEmissionService.class);
        var service = new EnergieOngletServiceImpl(manager, facteurs);
        for (int annee : new int[]{2025, 2026}) {
            var onglet = new Annee(annee).getEnergieOnglet();
            onglet.setConsoGaz(120f);
            onglet.setUniteGaz(EnumEnergie_UniteGaz.MWH_PCS);
            when(manager.getEnergieOngletById((long) annee)).thenReturn(onglet);

            var facteur = new FacteurEmission();
            facteur.setFacteurEmission(annee == 2025 ? 100f : 200f);
            when(facteurs.findByCategorieAndTypeAndUnite(
                    annee, FacteurEmissionParametre.ENERGIE, FacteurEmissionParametre.ENERGIE_.GAZ,
                    EnumEnergie_UniteGaz.MWH_PCS.getLibelle())).thenReturn(facteur);
        }

        assertEquals(12f, service.getEnergieResultat(2025L).getTotalPosteFluides(), 0.001f);
        assertEquals(24f, service.getEnergieResultat(2026L).getTotalPosteFluides(), 0.001f);
    }
}
