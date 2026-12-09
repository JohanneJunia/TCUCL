package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

final class ChampsHistoriques {
    record Champ(String cle, String source, String unite, BigDecimal actuelle, BigDecimal proposee) {
        public boolean isConflit() {
            return actuelle != null && actuelle.compareTo(proposee) != 0;
        }
    }

    private enum Cible {
        SALARIES("general_onglet", "nb_salarie", "ACCUEIL — Nombre de salariés", "personnes"),
        ETUDIANTS("general_onglet", "nb_etudiant", "ACCUEIL — Nombre d’étudiants", "personnes"),
        CHAUFFAGE("energie_onglet", "conso_elec_chauffage", "ENERGIE!D11", "MWh PCS"),
        ELECTRICITE("energie_onglet", "conso_elec_specifique", "ENERGIE!D12", "MWh PCS"),
        EAU("energie_onglet", "conso_eau", "ENERGIE!E13", "m³");

        final String table, colonne, source, unite;
        Cible(String table, String colonne, String source, String unite) {
            this.table=table; this.colonne=colonne; this.source=source; this.unite=unite;
        }
    }

    static List<Champ> comparer(JdbcTemplate db, long anneeId, LecteurBilan.Bilan bilan, boolean verrouiller) {
        Map<String,Object> energie = new HashMap<>();
        bilan.postes().stream().filter(p -> p.nom().equals("ENERGIE")).flatMap(p -> p.cellules().stream())
            .forEach(c -> energie.put(c.adresse(), c.valeur()));
        var champs = new ArrayList<Champ>();
        for (var cible : Cible.values()) {
            Object valeur = switch (cible) {
                case SALARIES -> bilan.salaries();
                case ETUDIANTS -> bilan.etudiants();
                default -> energie.get(cible.source.substring(8));
            };
            if (!(valeur instanceof Number nombre)) continue;
            if (cible.table.equals("energie_onglet")) {
                boolean eau = cible == Cible.EAU;
                String ligne = cible.source.substring(9);
                String libelle = switch(cible) {
                    case EAU -> "CONSOMMATION D'EAU";
                    case ELECTRICITE -> "CONSOMMATION ELECTRICITE SPECIFIQUE";
                    default -> "CONSOMMATION ELECTRICITE POUR LE CHAUFFAGE";
                };
                if (!LecteurBilan.cle(String.valueOf(energie.get("A"+ligne))).equals(libelle)
                        || !LecteurBilan.cle(String.valueOf(energie.get(eau?"E6":"D6"))).equals(eau?"EN M3":"EN MWH PCS")) {
                    bilan.avertissements().add(cible.source+" : libellé ou unité inattendu, champ ignoré.");
                    continue;
                }
            }
            var valeurs = db.queryForList("select "+cible.colonne+" from "+cible.table+" where annee_id=?"
                    +(verrouiller?" for update":""), BigDecimal.class, anneeId);
            if (valeurs.size()!=1) {
                bilan.erreurs().add(cible.source+" : onglet cible absent ou ambigu.");
                continue;
            }
            champs.add(new Champ(cible.name(), cible.source, cible.unite, valeurs.get(0), new BigDecimal(nombre.toString())));
        }
        ImportActivites.comparer(db, anneeId, bilan, verrouiller, champs);
        return champs;
    }

    static JournalImportHistorique.Cible cible(String cle) {
        var activite = ImportActivites.cible(cle);
        if (activite != null) return activite;
        Cible cible = Cible.valueOf(cle);
        return new JournalImportHistorique.Cible(cible.table, cible.colonne, "annee_id=?");
    }

    static List<JournalImportHistorique.Modification> appliquer(JdbcTemplate db, long anneeId,
            List<Champ> champs, Set<String> remplacer) {
        var journal = new ArrayList<JournalImportHistorique.Modification>();
        for (Champ champ : champs) {
            if (champ.actuelle()!=null && !remplacer.contains(champ.cle())) continue;
            if (JournalImportHistorique.identiques(champ.actuelle(), champ.proposee())) continue;
            var modification = JournalImportHistorique.appliquer(db, anneeId, champ);
            if (modification != null) journal.add(modification);
        }
        return journal;
    }
}
