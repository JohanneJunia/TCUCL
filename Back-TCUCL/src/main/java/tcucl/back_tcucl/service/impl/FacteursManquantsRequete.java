package tcucl.back_tcucl.service.impl;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Facteurs d'émission absents rencontrés pendant le traitement d'une requête HTTP.
 * Un facteur absent vaut 0 dans les calculs : sans ce releve, le résultat d'un onglet
 * serait sous-estimé sans aucun signal pour l'utilisateur.
 */
public final class FacteursManquantsRequete {
    public static final String ENTETE = "X-Facteurs-Manquants";
    public static final String ENTETE_DETAIL = "X-Facteurs-Manquants-Detail";
    static final int DETAIL_MAX = 20;
    private static final ThreadLocal<Set<String>> ACTUEL = new ThreadLocal<>();

    private FacteursManquantsRequete() {}

    public static void ouvrir() { ACTUEL.set(new LinkedHashSet<>()); }

    public static void fermer() { ACTUEL.remove(); }

    static void signaler(int annee, String categorie, String type, String unite) {
        var releve = ACTUEL.get();
        if (releve == null) return;
        StringBuilder libelle = new StringBuilder();
        libelle.append(categorie == null ? "?" : categorie).append(" / ").append(type == null ? "?" : type);
        if (unite != null && !unite.isBlank()) libelle.append(" / ").append(unite);
        releve.add(libelle.append(" (").append(annee).append(')').toString());
    }

    public static Set<String> lire() {
        var releve = ACTUEL.get();
        return releve == null ? Set.of() : Set.copyOf(releve);
    }

    /** Détail encodé pour un en-tête HTTP (ISO-8859-1) : libellés URL-encodés séparés par « ; ». */
    public static String detailEncode(Set<String> facteurs) {
        return facteurs.stream().sorted().limit(DETAIL_MAX)
                .map(f -> URLEncoder.encode(f, StandardCharsets.UTF_8).replace("+", "%20"))
                .collect(Collectors.joining(";"));
    }
}
