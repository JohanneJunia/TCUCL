package tcucl.back_tcucl.manager;

import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;

public interface FacteurEmissionManager {

    java.util.List<FacteurEmission> facteursDeAnnee(int annee);
    Integer anneeEffective(int annee);
    tcucl.back_tcucl.dto.ReferentielFacteursDto.Fichier fichierDeAnnee(int annee);
    void verrouillerAnnee(int annee);
    void enregistrerFichier(int annee, String nom, byte[] contenu, String empreinte);

    void deleteByAnneeValidite(int annee);

    void save(FacteurEmission facteurEmission);

    FacteurEmission findByCategorieAndTypeAndUnite(int annee, String categorie, String type, String unite);
    FacteurEmission findByCategorieAndType(int annee, String categorie, String type);
}
