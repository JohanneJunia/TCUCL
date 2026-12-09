package tcucl.back_tcucl.service.impl;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.exceptionPersonnalisee.NonTrouveGeneralCustomException;
import tcucl.back_tcucl.manager.FacteurEmissionManager;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DiagnosticCalculEGESTest {
    @Test
    void facteurManquantEstSignaleUneSeuleFoisEtSansFuiteVersAutreBilan() {
        var manager = mock(FacteurEmissionManager.class);
        when(manager.findByCategorieAndTypeAndUnite(2026, "Énergie", "Gaz", "MWh"))
                .thenThrow(new NonTrouveGeneralCustomException("absent"));
        var service = new FacteurEmissionServiceImpl(manager);
        var premier = new SyntheseEGESResultatDto();
        try (var scope = new DiagnosticCalculEGES(premier)) {
            DiagnosticCalculEGES.poste("Énergie");
            assertEquals(0f, service.findByCategorieAndTypeAndUnite(2026,"Énergie","Gaz","MWh").getFacteurEmission());
            service.findByCategorieAndTypeAndUnite(2026,"Énergie","Gaz","MWh");
        }
        assertFalse(premier.isCalculComplet());
        assertEquals(1, premier.getAvertissementsCalcul().size());
        assertTrue(premier.getAvertissementsCalcul().iterator().next().contains("2026"));
        var suivant = new SyntheseEGESResultatDto();
        try (var scope = new DiagnosticCalculEGES(suivant)) {
            var zero = new FacteurEmission();
            zero.setFacteurEmission(0f);
            when(manager.findByCategorieAndType(2026,"A","B")).thenReturn(zero);
            assertEquals(0f, service.findByCategorieAndType(2026,"A","B").getFacteurEmission());
        }
        assertTrue(suivant.isCalculComplet());
    }

    @Test
    void contexteEstRestaureApresException() {
        var exterieur = new SyntheseEGESResultatDto();
        var interieur = new SyntheseEGESResultatDto();
        try (var scope = new DiagnosticCalculEGES(exterieur)) {
            assertThrows(IllegalStateException.class, () -> {
                try (var nested = new DiagnosticCalculEGES(interieur)) {
                    DiagnosticCalculEGES.signaler("Interne");
                    throw new IllegalStateException();
                }
            });
            DiagnosticCalculEGES.signaler("Externe");
        }
        DiagnosticCalculEGES.signaler("Hors contexte");
        assertEquals(1, exterieur.getAvertissementsCalcul().size());
        assertEquals(1, interieur.getAvertissementsCalcul().size());
    }
}
