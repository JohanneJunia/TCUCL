package tcucl.back_tcucl.service.impl.onglet;

import org.springframework.stereotype.Service;
import tcucl.back_tcucl.dto.onglet.autreImmobilisation.AutreImmobilisationOngletDto;
import tcucl.back_tcucl.dto.onglet.autreImmobilisation.AutreImmobilisationResultatDto;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmissionParametre;
import tcucl.back_tcucl.entity.onglet.AutreImmobilisationOnglet;
import tcucl.back_tcucl.manager.AutreImmobilisationOngletManager;
import tcucl.back_tcucl.service.AutreImmobilisationOngletService;
import tcucl.back_tcucl.service.FacteurEmissionService;

@Service
public class AutreImmobilisationOngletServiceImpl implements AutreImmobilisationOngletService {

    private final AutreImmobilisationOngletManager autreImmobilisationOngletManager;
    private final FacteurEmissionService facteurEmissionService;


    public AutreImmobilisationOngletServiceImpl(AutreImmobilisationOngletManager autreImmobilisationOngletManager, FacteurEmissionService facteurEmissionService) {
        this.autreImmobilisationOngletManager = autreImmobilisationOngletManager;
        this.facteurEmissionService = facteurEmissionService;
    }

    @Override
    public AutreImmobilisationOnglet getAutreImmobilisationOngletById(Long ongletId) {
        return autreImmobilisationOngletManager.getAutreImmobilisationOngletById(ongletId);
    }

    @Override
    public void updateAutreImmobilisationOngletPartiel(Long ongletId, AutreImmobilisationOngletDto autreImmobilisationOngletDto) {
        autreImmobilisationOngletManager.updateAutreImmobilisationOngletPartiel(ongletId, autreImmobilisationOngletDto);
    }

    @Override
    public AutreImmobilisationResultatDto getAutreImmobilisationResultat(Long ongletId) {
        AutreImmobilisationOnglet autreImmobilisationOnglet = autreImmobilisationOngletManager.getAutreImmobilisationOngletById(ongletId);
        int anneeBilan = autreImmobilisationOnglet.getAnnee().getAnneeValeur();
        AutreImmobilisationResultatDto autreImmobilisationResultatDto = new AutreImmobilisationResultatDto();

        if (Boolean.TRUE.equals(autreImmobilisationOnglet.getInstallationComplete_IsEmissionGESConnues())){
            autreImmobilisationResultatDto.setInstallationComplete(autreImmobilisationOnglet.getInstallationComplete_EmissionDeGes());
        } else {
            autreImmobilisationResultatDto.setInstallationComplete(0f);
        }

        var a=autreImmobilisationOnglet;
        autreImmobilisationResultatDto.setPanneaux(Boolean.TRUE.equals(a.getPanneaux_IsEmissionGESConnues()) ?
            a.getPanneaux_EmissionDeGes() : amortir("Panneaux",a.getPanneaux_PuissanceTotale(),a.getPanneaux_DureeDeVie(),
                ()->facteurEmissionService.findByCategorieAndType(anneeBilan,FacteurEmissionParametre.PHOTOVOLTAIQUE,"Panneaux").getFacteurEmission()*25f));
        autreImmobilisationResultatDto.setOnduleurs(Boolean.TRUE.equals(a.getOnduleur_IsEmissionGESConnues()) ?
            a.getOnduleur_EmissionDeGes() : amortir("Onduleurs",a.getOnduleur_PuissanceTotale(),a.getOnduleur_DureeDeVie(),
                ()->facteurEmissionService.findByCategorieAndType(anneeBilan,FacteurEmissionParametre.PHOTOVOLTAIQUE,"Onduleurs").getFacteurEmission()*25f));
        float cable=0f;
        if(Boolean.TRUE.equals(a.getCablageEtStructure_IsEmissionGESConnues())){
            Float annuel=a.getCablageEtStructure_EmissionDeGes();
            if(annuel==null||!Float.isFinite(annuel)||annuel<0f)
                tcucl.back_tcucl.service.impl.DiagnosticCalculEGES.signaler("Câblage photovoltaïque : émissions annuelles invalides.");
            else if(Boolean.TRUE.equals(a.getInstallationComplete_IsEmissionGESConnues())&&annuel>0)
                tcucl.back_tcucl.service.impl.DiagnosticCalculEGES.signaler("Câblage photovoltaïque : risque de double comptage avec installation complète.");
            else cable=annuel;
        }
        autreImmobilisationResultatDto.setCablageEtStructure(cable);
        autreImmobilisationResultatDto.setTotalPostePhotovoltaique(
            autreImmobilisationResultatDto.getInstallationComplete()+autreImmobilisationResultatDto.getPanneaux()+autreImmobilisationResultatDto.getOnduleurs()+cable);

        autreImmobilisationResultatDto.setGroupesElectrogenes(amortir("Groupes électrogènes",a.getGroupesElectrogenes_Nombre(),a.getGroupesElectrogenes_DureeAmortissement(),
            ()->Boolean.TRUE.equals(a.getGroupesElectrogenes_IsEmissionConnue())?a.getGroupesElectrogenes_EmissionReelle():
                facteurEmissionService.findByCategorieAndType(anneeBilan,FacteurEmissionParametre.AUTRES_IMMOBILISATIONS,"Groupes électrogènes").getFacteurEmission()*a.getGroupesElectrogenes_PoidsDuProduit()));
        autreImmobilisationResultatDto.setMoteurElectrique(amortir("Moteur électrique",a.getMoteurElectrique_Nombre(),a.getMoteurElectrique_DureeAmortissement(),
            ()->Boolean.TRUE.equals(a.getMoteurElectrique_IsEmissionConnue())?a.getMoteurElectrique_EmissionReelle():
                facteurEmissionService.findByCategorieAndType(anneeBilan,FacteurEmissionParametre.AUTRES_IMMOBILISATIONS,"Moteur électrique").getFacteurEmission()*a.getMoteurElectrique_PoidsDuProduit()));
        autreImmobilisationResultatDto.setAutresMachinesEnKgDeMachine(amortir("Autres machines kg",a.getAutresMachinesKg_Nombre(),a.getAutresMachinesKg_DureeAmortissement(),
            ()->Boolean.TRUE.equals(a.getAutresMachinesKg_IsEmissionConnue())?a.getAutresMachinesKg_EmissionReelle():
                facteurEmissionService.findByCategorieAndType(anneeBilan,FacteurEmissionParametre.AUTRES_IMMOBILISATIONS,"Autres machines en kg de machines").getFacteurEmission()*a.getAutresMachinesKg_PoidsDuProduit()));
        autreImmobilisationResultatDto.setAutresMachineEnEurosDachats(amortir("Autres machines euros",a.getAutresMachinesEur_Nombre(),a.getAutresMachinesEur_DureeAmortissement(),
            ()->Boolean.TRUE.equals(a.getAutresMachinesEur_IsEmissionConnue())?a.getAutresMachinesEur_EmissionReelle():
                facteurEmissionService.findByCategorieAndType(anneeBilan,FacteurEmissionParametre.AUTRES_IMMOBILISATIONS,"Autres machines en € d'achats").getFacteurEmission()));
        autreImmobilisationResultatDto.setTotalPosteBatiment(
            autreImmobilisationResultatDto.getGroupesElectrogenes()+autreImmobilisationResultatDto.getMoteurElectrique()+
            autreImmobilisationResultatDto.getAutresMachinesEnKgDeMachine()+autreImmobilisationResultatDto.getAutresMachineEnEurosDachats());
        return autreImmobilisationResultatDto;
    }

    private static float amortir(String poste,Number quantite,Number duree,java.util.function.Supplier<Float> emissionUnitaire) {
        if(quantite!=null && quantite.doubleValue()==0)return 0f;
        if(quantite==null || !Double.isFinite(quantite.doubleValue()) || quantite.doubleValue()<0 ||
            duree==null || !Double.isFinite(duree.doubleValue()) || duree.doubleValue()<=0) {
            tcucl.back_tcucl.service.impl.DiagnosticCalculEGES.signaler(poste+" : quantité ou durée d'amortissement invalide.");
            return 0f;
        }
        Float f=emissionUnitaire.get();
        double valeur=f==null?Double.NaN:f*quantite.doubleValue()/(duree.doubleValue()*1000d);
        if(!Float.isFinite((float)valeur)) {
            tcucl.back_tcucl.service.impl.DiagnosticCalculEGES.signaler(poste+" : résultat d'amortissement invalide.");
            return 0f;
        }
        return (float)valeur;
    }
}
