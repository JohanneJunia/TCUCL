package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** Les cibles SQL proviennent exclusivement des mappings métier, jamais du client. */
final class JournalImportHistorique {
    private JournalImportHistorique() {}

    record Modification(long anneeId, long ligneId, String cle, String source,
                        BigDecimal avant, BigDecimal apres) {}
    record EtatChamp(Modification modification, BigDecimal actuelle, boolean conflit, String motif) {}
    record Ligne(long id, BigDecimal valeur) {}

    record Cible(String table, String colonne, String filtre, boolean booleen) {
        Cible(String table,String colonne,String filtre){this(table,colonne,filtre,false);}
        String expression(){return booleen?"case when "+colonne+" then 1 when not "+colonne+" then 0 else null end":colonne;}
        List<Ligne> lire(JdbcTemplate db, long anneeId, boolean verrouiller) {
            if (verrouiller && (table.equals("achat_consommable") || table.equals("achat_textile") || table.equals("achat_restauration") || table.equals("dechet"))) {
                // Empêche le remplacement du lien vers le consommable pendant la restauration.
                db.queryForList("select annee_id from " + (table.equals("dechet") ? "dechet_onglet" : "achat_onglet") + " where annee_id=? for update", Long.class, anneeId);
            }
            return db.query("select id," + expression() + " from " + table + " where " + filtre
                    + (verrouiller ? " for update" : ""), (rs, i) ->
                    new Ligne(rs.getLong(1), rs.getBigDecimal(2)), anneeId);
        }

        BigDecimal ecrire(JdbcTemplate db, long anneeId, long ligneId, BigDecimal valeur) {
            var lignes = db.query("update " + table +  " set " + colonne + (booleen?"=(?::integer <> 0)":"=?") + " where id=? and "
                    + filtre + " returning " + expression(), (rs, i) -> rs.getBigDecimal(1),
                    valeur, ligneId, anneeId);
            if (lignes.size() != 1) throw new IllegalStateException("Ligne métier introuvable.");
            return lignes.get(0); // Valeur réellement stockée (y compris arrondi PostgreSQL real).
        }
    }

    static boolean identiques(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    static Modification appliquer(JdbcTemplate db, long anneeId, ChampsHistoriques.Champ champ) {
        Cible cible = ChampsHistoriques.cible(champ.cle());
        var lignes = cible.lire(db, anneeId, true);
        if (lignes.size() != 1 || !identiques(lignes.get(0).valeur(), champ.actuelle()))
            throw new IllegalStateException("La donnée métier a changé pendant l'import : " + champ.source());
        Ligne ligne = lignes.get(0);
        BigDecimal apres = cible.ecrire(db, anneeId, ligne.id(), champ.proposee());
        return identiques(ligne.valeur(), apres) ? null :
                new Modification(anneeId, ligne.id(), champ.cle(), champ.source(), ligne.valeur(), apres);
    }

    static List<EtatChamp> examiner(JdbcTemplate db, long entiteId, int annee,
                                     List<Modification> journal, boolean verrouiller) {
        var etats = new ArrayList<EtatChamp>();
        var annees = db.queryForList("select id from annee where entite_id=? and annee_valeur=?"
                + (verrouiller ? " for update" : ""), Long.class, entiteId, annee);
        for (Modification m : journal) {
            if (annees.size() != 1 || annees.get(0) != m.anneeId()) {
                etats.add(new EtatChamp(m, null, true, "Année métier introuvable ou remplacée."));
                continue;
            }
            var lignes = ChampsHistoriques.cible(m.cle()).lire(db, m.anneeId(), verrouiller);
            if (lignes.size() != 1 || lignes.get(0).id() != m.ligneId()) {
                etats.add(new EtatChamp(m, null, true, "Ligne métier introuvable ou remplacée."));
                continue;
            }
            BigDecimal actuelle = lignes.get(0).valeur();
            boolean conflit = !identiques(actuelle, m.apres());
            etats.add(new EtatChamp(m, actuelle, conflit,
                    conflit ? "Valeur modifiée depuis l’import." : null));
        }
        return etats;
    }

    // Appel uniquement après examen complet sous verrou, dans la même transaction.
    static void restaurer(JdbcTemplate db, List<EtatChamp> etats) {
        if (etats.stream().anyMatch(EtatChamp::conflit))
            throw new IllegalStateException("Restauration en conflit.");
        for (EtatChamp e : etats) {
            Modification m = e.modification();
            BigDecimal valeur = ChampsHistoriques.cible(m.cle())
                    .ecrire(db, m.anneeId(), m.ligneId(), m.avant());
            if (!identiques(valeur, m.avant()))
                throw new IllegalStateException("Valeur d'origine non restaurée : " + m.source());
        }
    }
}
