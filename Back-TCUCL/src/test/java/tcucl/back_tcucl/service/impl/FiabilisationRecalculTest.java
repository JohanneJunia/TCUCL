package tcucl.back_tcucl.service.impl;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.onglet.AutreImmobilisationOnglet;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.historique.FacteursRecalculHistorique;
import tcucl.back_tcucl.manager.AutreImmobilisationOngletManager;
import tcucl.back_tcucl.manager.FacteurEmissionManager;
import tcucl.back_tcucl.service.FacteurEmissionService;
import tcucl.back_tcucl.service.impl.onglet.AutreImmobilisationOngletServiceImpl;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FiabilisationRecalculTest {
    @Test void aucunEquipementNeProduitNiNanNiRechercheSuperflue(){
        var m=mock(AutreImmobilisationOngletManager.class);var f=mock(FacteurEmissionService.class);
        var a=new AutreImmobilisationOnglet();a.setAnnee(new Annee(2025));when(m.getAutreImmobilisationOngletById(1L)).thenReturn(a);
        var service=new AutreImmobilisationOngletServiceImpl(m,f);var diagnostic=new SyntheseEGESResultatDto();
        try(var c=new DiagnosticCalculEGES(diagnostic)){
            var resultat=service.getAutreImmobilisationResultat(1L);
            assertEquals(0f,resultat.getTotalPosteBatiment());assertEquals(0f,resultat.getTotalPostePhotovoltaique());
        }
        assertTrue(diagnostic.isCalculComplet());verifyNoInteractions(f);
    }
    @Test void uneDureeInvalideNeffacePasLesAutresEquipements(){
        var m=mock(AutreImmobilisationOngletManager.class);var f=mock(FacteurEmissionService.class);
        var a=new AutreImmobilisationOnglet();a.setAnnee(new Annee(2025));when(m.getAutreImmobilisationOngletById(1L)).thenReturn(a);
        a.setPanneaux_PuissanceTotale(5f);a.setPanneaux_DureeDeVie(0);
        a.setOnduleur_IsEmissionGESConnues(true);a.setOnduleur_EmissionDeGes(3f);
        var diagnostic=new SyntheseEGESResultatDto();
        try(var c=new DiagnosticCalculEGES(diagnostic)){
            var resultat=new AutreImmobilisationOngletServiceImpl(m,f).getAutreImmobilisationResultat(1L);
            assertEquals(3f,resultat.getTotalPostePhotovoltaique());
        }
        assertFalse(diagnostic.isCalculComplet());assertTrue(diagnostic.getAvertissementsCalcul().toString().contains("durée"));
    }
    @Test void facteurValideDuReferentielRestePrioritaire(){
        var manager=mock(FacteurEmissionManager.class);
        var service=new FacteurEmissionServiceImpl(manager);var officiel=new FacteurEmission();officiel.setFacteurEmission(8f);
        when(manager.findByCategorieAndTypeAndUnite(2025,"Verre","Recyclage","produit")).thenReturn(officiel);
        var local=new FacteursRecalculHistorique.Facteur(2025,"Verre","Recyclage","produit",BigDecimal.TEN,"DECHETS!D7");
        try(var c=FacteursRecalculHistorique.ouvrir(2025,List.of(new FacteursRecalculHistorique.Decision(local,"admin","date","motif")))){
            assertEquals(8f,service.findByCategorieAndTypeAndUnite(2025,"Verre","Recyclage","produit").getFacteurEmission());
            // Un facteur réellement absent peut être récupéré, sans avertissement de facteur manquant.
            when(manager.findByCategorieAndTypeAndUnite(2025,"Verre","Recyclage","produit")).thenThrow(new tcucl.back_tcucl.exceptionPersonnalisee.NonTrouveGeneralCustomException("absent"));
            var diagnostic=new SyntheseEGESResultatDto();
            try(var d=new DiagnosticCalculEGES(diagnostic)){assertEquals(10f,service.findByCategorieAndTypeAndUnite(2025,"Verre","Recyclage","produit").getFacteurEmission());}
            assertTrue(diagnostic.isCalculComplet());
        }
    }
}
