package tcucl.back_tcucl.dto;

import java.time.Instant;
import java.util.List;

public final class ReferentielFacteursDto {
    private ReferentielFacteursDto() {}

    public record Fichier(String nom, Instant importeLe, String empreinte) {}
    public record Etat(int annee, int nombreFacteurs, Fichier fichier, Integer anneeEffective) {}
    public record Difference(String categorie, String type, String unite,
                             Float ancienneValeur, Float nouvelleValeur, String action) {}
    public record Apercu(Etat etat, String nomFichier, String empreinte,
                         int nombreFacteurs, int ajouts, int modifications, int suppressions,
                         List<Difference> differences) {}
}
