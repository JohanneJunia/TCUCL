package tcucl.back_tcucl.manager;

import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;

public interface FacteurEmissionManager {

    void deleteByAnneeValidite(int annee);

    void save(FacteurEmission facteurEmission);

    FacteurEmission findByCategorieAndTypeAndUnite(int annee, String categorie, String type, String unite);
    FacteurEmission findByCategorieAndType(int annee, String categorie, String type);
}
