package tcucl.back_tcucl.historique;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmissionParametre;
import tcucl.back_tcucl.entity.onglet.mobInternationale.Voyage;
import tcucl.back_tcucl.entity.onglet.mobInternationale.enums.EnumMobInternationale_Pays;
import tcucl.back_tcucl.manager.MobInternationalOngletManager;
import tcucl.back_tcucl.service.FacteurEmissionService;
import tcucl.back_tcucl.service.impl.onglet.MobInternationalOngletServiceImpl;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MobiliteInternationaleFacteursTest {
    @Test void seulsLesModesUtilisesRequierentLeurFacteur(){
        var manager=mock(MobInternationalOngletManager.class);
        var facteurs=mock(FacteurEmissionService.class);
        var annee=new Annee(2024);
        annee.getGeneralOnglet().setNbSalarie(10);
        annee.getGeneralOnglet().setNbEtudiant(100);
        var onglet=annee.getMobInternationalOnglet();
        when(manager.getMobInternationalOngletById(1L)).thenReturn(onglet);
        var vol=new Voyage();vol.setPays(EnumMobInternationale_Pays.GRECE);
        vol.setFormationContinueAvion(10);onglet.getVoyages().add(vol);
        var train=new Voyage();train.setPays(EnumMobInternationale_Pays.BELGIQUE);
        train.setProsTrain(5);onglet.getVoyages().add(train);
        var fAvion=new FacteurEmission();fAvion.setFacteurEmission(199.1f);
        var fTrain=new FacteurEmission();fTrain.setFacteurEmission(10f);
        when(facteurs.findByCategorieAndType(2024,FacteurEmissionParametre.MOBILITE_LONGUE_DISTANCE_AVION,"Grece")).thenReturn(fAvion);
        when(facteurs.findByCategorieAndType(2024,FacteurEmissionParametre.MOBILITE_LONGUE_DISTANCE_TRAIN_NOMBRE,"Belgique")).thenReturn(fTrain);
        var resultat=new MobInternationalOngletServiceImpl(manager,facteurs).getMobInternationalResultat(1L);
        assertEquals(6.7694f,resultat.getEmissionGesFormationContinueEurope(),0.00001f);
        assertEquals(0.1f,resultat.getEmissionGesProEurope(),0.00001f);
        verify(facteurs).findByCategorieAndType(2024,FacteurEmissionParametre.MOBILITE_LONGUE_DISTANCE_AVION,"Grece");
        verify(facteurs).findByCategorieAndType(2024,FacteurEmissionParametre.MOBILITE_LONGUE_DISTANCE_TRAIN_NOMBRE,"Belgique");
        verifyNoMoreInteractions(facteurs);
    }
}
