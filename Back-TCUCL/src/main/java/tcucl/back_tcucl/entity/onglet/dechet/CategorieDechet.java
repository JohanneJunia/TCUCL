package tcucl.back_tcucl.entity.onglet.dechet;

import jakarta.persistence.*;

@Entity
@Table(name = "categorie_dechet")
public class CategorieDechet {
    @Id private String code;
    private String categorie;
    private String traitement;

    public String getCode() { return code; }
    public String getCategorie() { return categorie; }
    public String getTraitement() { return traitement; }
}
