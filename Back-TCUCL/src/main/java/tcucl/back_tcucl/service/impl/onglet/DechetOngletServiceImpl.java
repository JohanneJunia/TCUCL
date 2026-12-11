package tcucl.back_tcucl.service.impl.onglet;

import org.springframework.stereotype.Service;
import tcucl.back_tcucl.dto.onglet.dechet.DechetOngletDto;
import tcucl.back_tcucl.dto.onglet.dechet.DechetResultatDto;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmissionParametre;
import tcucl.back_tcucl.entity.onglet.dechet.Dechet;
import tcucl.back_tcucl.entity.onglet.dechet.DechetOnglet;
import tcucl.back_tcucl.manager.DechetOngletManager;
import tcucl.back_tcucl.service.DechetOngletService;
import tcucl.back_tcucl.service.FacteurEmissionService;

@Service
public class DechetOngletServiceImpl implements DechetOngletService {

    private final DechetOngletManager dechetOngletManager;
    private final tcucl.back_tcucl.repository.CategorieDechetRepository categories;
    private final FacteurEmissionService facteurEmissionService;

    public DechetOngletServiceImpl(DechetOngletManager dechetOngletManager, FacteurEmissionService facteurEmissionService, tcucl.back_tcucl.repository.CategorieDechetRepository categories) {
        this.categories = categories;
        this.dechetOngletManager = dechetOngletManager;
        this.facteurEmissionService = facteurEmissionService;
    }

    @Override
    public DechetOnglet getDechetOngletById(Long ongletId) {
        return dechetOngletManager.getDechetOngletById(ongletId);
    }

    @Override
    public void updateDechetOngletPartiel(Long ongletId, DechetOngletDto dechetOngletDto) {
        dechetOngletManager.updateDechetOngletPartiel(ongletId, dechetOngletDto);
    }

    @Override
    public DechetResultatDto getDechetResultat(Long ongletId) {
        DechetOnglet onglet = dechetOngletManager.getDechetOngletById(ongletId);
        int anneeBilan = onglet.getAnnee().getAnneeValeur();
        DechetResultatDto resultatDto = new DechetResultatDto();

        Dechet orduresMenageres = onglet.getOrdures_menageres();
        Float facteurEmissionProduit = orduresMenageres.getQuantiteTonne() == 0f ? 0f : facteurEmissionService.findByCategorieAndTypeAndUnite(anneeBilan,
                FacteurEmissionParametre.ORDURES_MENAGERES,
                FacteurEmissionParametre.ORDURES_MENAGERES_.DEFAUT,
                FacteurEmissionParametre.ORDURES_MENAGERES_.DEFAUT_.PRODUIT
        ).getFacteurEmission();
        Float facteurEmissionEvite = orduresMenageres.getQuantiteTonne() == 0f ? 0f : facteurEmissionService.findByCategorieAndTypeAndUnite(anneeBilan,
                FacteurEmissionParametre.ORDURES_MENAGERES,
                FacteurEmissionParametre.ORDURES_MENAGERES_.DEFAUT,
                FacteurEmissionParametre.ORDURES_MENAGERES_.DEFAUT_.EVITE
        ).getFacteurEmission();
        Float orduresMenageresProduit = orduresMenageres.getQuantiteTonne() * facteurEmissionProduit / 1000f;
        Float orduresMenageresEvite = orduresMenageres.getQuantiteTonne() * facteurEmissionEvite / 1000f;

        Dechet cartons = onglet.getCartons();
        facteurEmissionProduit = cartons.getQuantiteTonne() == 0f ? 0f : facteurEmissionService.findByCategorieAndTypeAndUnite(anneeBilan,
                FacteurEmissionParametre.CARTONS,
                cartons.getTraitement().getLibelle(),
                FacteurEmissionParametre.ORDURES_MENAGERES_.DEFAUT_.PRODUIT
        ).getFacteurEmission();
        facteurEmissionEvite = cartons.getQuantiteTonne() == 0f ? 0f : facteurEmissionService.findByCategorieAndTypeAndUnite(anneeBilan,
                FacteurEmissionParametre.CARTONS,
                cartons.getTraitement().getLibelle(),
                FacteurEmissionParametre.ORDURES_MENAGERES_.DEFAUT_.EVITE
        ).getFacteurEmission();
        Float cartonsProduit = cartons.getQuantiteTonne() * facteurEmissionProduit / 1000f;
        Float cartonsEvite = cartons.getQuantiteTonne() * facteurEmissionEvite / 1000f;

        Dechet verre = onglet.getVerre();
        facteurEmissionProduit = verre.getQuantiteTonne() == 0f ? 0f : facteurEmissionService.findByCategorieAndTypeAndUnite(anneeBilan,
                FacteurEmissionParametre.VERRE,
                verre.getTraitement().getLibelle(),
                FacteurEmissionParametre.ORDURES_MENAGERES_.DEFAUT_.PRODUIT
        ).getFacteurEmission();
        facteurEmissionEvite = verre.getQuantiteTonne() == 0f ? 0f : facteurEmissionService.findByCategorieAndTypeAndUnite(anneeBilan,
                FacteurEmissionParametre.VERRE,
                verre.getTraitement().getLibelle(),
                FacteurEmissionParametre.ORDURES_MENAGERES_.DEFAUT_.EVITE
        ).getFacteurEmission();
        Float verreProduit = verre.getQuantiteTonne() * facteurEmissionProduit / 1000f;
        Float verreEvite = verre.getQuantiteTonne() * facteurEmissionEvite / 1000f;

        Dechet metaux = onglet.getMetaux();
        facteurEmissionProduit = metaux.getQuantiteTonne() == 0f ? 0f : facteurEmissionService.findByCategorieAndTypeAndUnite(anneeBilan,
                FacteurEmissionParametre.METAUX,
                metaux.getTraitement().getLibelle(),
                FacteurEmissionParametre.ORDURES_MENAGERES_.DEFAUT_.PRODUIT
        ).getFacteurEmission();
        facteurEmissionEvite = metaux.getQuantiteTonne() == 0f ? 0f : facteurEmissionService.findByCategorieAndTypeAndUnite(anneeBilan,
                FacteurEmissionParametre.METAUX,
                metaux.getTraitement().getLibelle(),
                FacteurEmissionParametre.ORDURES_MENAGERES_.DEFAUT_.EVITE
        ).getFacteurEmission();
        Float metauxProduit = metaux.getQuantiteTonne() * facteurEmissionProduit / 1000f;
        Float metauxEvite = metaux.getQuantiteTonne() * facteurEmissionEvite / 1000f;

        Dechet textile = onglet.getTextile();
        facteurEmissionProduit = textile.getQuantiteTonne() == 0f ? 0f : facteurEmissionService.findByCategorieAndTypeAndUnite(anneeBilan,
                FacteurEmissionParametre.DECHET_TEXTILE,
                FacteurEmissionParametre.DECHET_TEXTILE_.DEFAUT,
                FacteurEmissionParametre.ORDURES_MENAGERES_.DEFAUT_.PRODUIT
        ).getFacteurEmission();
        facteurEmissionEvite = textile.getQuantiteTonne() == 0f ? 0f : facteurEmissionService.findByCategorieAndTypeAndUnite(anneeBilan,
                FacteurEmissionParametre.DECHET_TEXTILE,
                FacteurEmissionParametre.DECHET_TEXTILE_.DEFAUT,
                FacteurEmissionParametre.ORDURES_MENAGERES_.DEFAUT_.EVITE
        ).getFacteurEmission();
        Float textileProduit = textile.getQuantiteTonne() * facteurEmissionProduit / 1000f;
        Float textileEvite = textile.getQuantiteTonne() * facteurEmissionEvite / 1000f;

        resultatDto.setOrdures_menageres(orduresMenageresProduit);
        resultatDto.setCartons(cartonsProduit);
        resultatDto.setVerre(verreProduit);
        resultatDto.setMetaux(metauxProduit);
        resultatDto.setTextile(textileProduit);

        resultatDto.setTotalProduit(
                orduresMenageresProduit + cartonsProduit + verreProduit + metauxProduit + textileProduit
        );
        resultatDto.setTotalEvite(
                orduresMenageresEvite + cartonsEvite + verreEvite + metauxEvite + textileEvite
        );

        for (var ligne : onglet.getQuantites().entrySet()) {
            if (ligne.getValue() == 0) continue;
            var categorie = categories.findById(ligne.getKey()).orElseThrow();
            for (String unite : java.util.List.of("produit", "evite")) {
                var facteur = facteurEmissionService.findByCategorieAndTypeAndUnite(anneeBilan,
                        categorie.getCategorie(), categorie.getTraitement(), unite);
                if (facteur.getId() == null && tcucl.back_tcucl.historique.FacteursRecalculHistorique.secours(
                    anneeBilan,categorie.getCategorie(),categorie.getTraitement(),unite)==null)
                    throw new tcucl.back_tcucl.exceptionPersonnalisee.FacteurManquantException("Facteur absent : " + categorie.getCategorie()
                            + " / " + categorie.getTraitement() + " / " + unite);
                float emission = ligne.getValue().floatValue() * facteur.getFacteurEmission() / 1000f;
                if ("produit".equals(unite)) resultatDto.setTotalProduit(resultatDto.getTotalProduit() + emission);
                else resultatDto.setTotalEvite(resultatDto.getTotalEvite() + emission);
            }
        }
        return resultatDto;
    }

}
