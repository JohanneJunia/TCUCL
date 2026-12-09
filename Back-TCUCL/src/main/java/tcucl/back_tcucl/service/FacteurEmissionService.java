package tcucl.back_tcucl.service;

import org.springframework.web.multipart.MultipartFile;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;

public interface FacteurEmissionService {

    tcucl.back_tcucl.dto.ReferentielFacteursDto.Etat etatAnnuel(int annee);
    tcucl.back_tcucl.dto.ReferentielFacteursDto.Apercu previsualiser(MultipartFile file, int annee);
    tcucl.back_tcucl.dto.ReferentielFacteursDto.Etat confirmer(MultipartFile file, int annee, String empreinte);
    void initialiserReferentiel(MultipartFile file, int annee);
    void importFacteurEmissionFromExcel(MultipartFile file, int annee);

    FacteurEmission findByCategorieAndTypeAndUnite(int annee, String categorie, String type, String unite);
    FacteurEmission findByCategorieAndType(int annee, String categorie, String type);
}
