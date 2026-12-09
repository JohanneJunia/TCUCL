package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

final class ImportActivites {
    private record Colonne(String feuille, String cellule, String libelle, String entete, String unite,
                           String table, String colonne, String filtre) {
        String cle() { return feuille + "!" + cellule; }
    }

    private static final List<Colonne> COLONNES = colonnes();

    private static List<Colonne> colonnes() {
        var resultat = new ArrayList<Colonne>();
        String[] modes = {"Voiture thermique", "Voiture électrique", "Voiture hybride", "Moto", "Train régional",
            "Bus", "Métro-tramway", "Vélo", "Trotinette électrique", "Vélo électrique", "Marche à pied"};
        String[] champs = {"voiture_thermique", "voiture_electrique", "voiture_hybride", "moto", "train_regional",
            "bus", "metro_tramway", "velo", "trottinette_electrique", "velo_electrique", "marcheapied"};
        for (int i=0; i<modes.length; i++) {
            for (boolean salarie : List.of(true,false)) {
                resultat.add(new Colonne("MOBILITE DOM-TRAV", (salarie?"B":"C")+(i+9), modes[i],
                    salarie?"Nb km salariés":"Nb km étudiants", "km", "mobilite_domicile_travail_onglet",
                    champs[i]+(salarie?"_salarie_km":"_etudiant_km"), "annee_id=?"));
            }
        }
        achat(resultat,"B5","Papier (en nb ramettes de 500 feuilles A4 ou en tonnes)","Nombre","ramettes","papier_nb");
        achat(resultat,"C5","Papier (en nb ramettes de 500 feuilles A4 ou en tonnes)","Quantité en Tonnes","t","papier_t");
        achat(resultat,"B6","Livers (en nb de livres de 300g ou en Tonnes)","Nombre","livres","livres_nb");
        achat(resultat,"C6","Livers (en nb de livres de 300g ou en Tonnes)","Quantité en Tonnes","t","livres_t");
        achat(resultat,"C7","Carton neuf","Quantité en Tonnes","t","carton_neuf_t");
        achat(resultat,"C8","Carton recyclé","Quantité en Tonnes","t","carton_recycle_t");
        achat(resultat,"D9","Petites fournitures","Quantité en €","€","petites_fournitures_eur");
        achat(resultat,"B10","Nb feuilles imprimées en jet d'encre","Nombre","feuilles","nb_feuilles_imprimees_jet_encre_nb");
        achat(resultat,"B11","Nb feuilles imprimées en toner","Nombre","feuilles","nb_feuilles_imprimees_toner_nb");
        achat(resultat,"D12","Produits pharmaceutiques","Quantité en €","€","produits_pharmaceutiques_eur");
        return List.copyOf(resultat);
    }

    private static void achat(List<Colonne> c, String cellule, String libelle, String entete, String unite, String colonne) {
        c.add(new Colonne("ACHATS",cellule,libelle,entete,unite,"achat_consommable",colonne,
            "id in (select achat_consommable_id from achat_onglet where annee_id=?)"));
    }

    static void comparer(JdbcTemplate db, long id, LecteurBilan.Bilan bilan, boolean verrouiller,
                         List<ChampsHistoriques.Champ> champs) {
        for (var poste : bilan.postes()) {
            var valeurs = new HashMap<String,Object>();
            for (var cellule : poste.cellules()) valeurs.put(cellule.adresse(),cellule.valeur());
            for (var c : COLONNES) {
                if (!c.feuille.equals(poste.nom()) || !valeurs.containsKey(c.cellule)) continue;
                String ligne = c.cellule.substring(1);
                boolean mobilite = c.feuille.equals("MOBILITE DOM-TRAV");
                String entete = c.cellule.substring(0,1)+(mobilite?"8":"4");
                if (!memeTexte(valeurs.get("A"+ligne),c.libelle) || !memeTexte(valeurs.get(entete),c.entete)) {
                    bilan.avertissements().add(c.cle()+" : libellé ou unité inattendu, valeur ignorée.");
                    continue;
                }
                Object valeur = valeurs.get(c.cellule);
                if (!(valeur instanceof BigDecimal n) || n.signum()<0 ||
                        (mobilite && (n.stripTrailingZeros().scale()>0 || n.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE))>0))) {
                    bilan.avertissements().add(c.cle()+" : quantité incompatible avec le formulaire.");
                    continue;
                }
                var lignes = db.queryForList("select "+c.colonne+" from "+c.table+" where "+c.filtre+
                    (verrouiller?" for update":""),BigDecimal.class,id);
                if (lignes.size()!=1) {
                    bilan.erreurs().add(c.cle()+" : ligne métier absente ou ambiguë.");
                    continue;
                }
                champs.add(new ChampsHistoriques.Champ(c.cle(),c.cle()+" — "+c.libelle,c.unite,lignes.get(0),n));
            }
        }
    }

    private static boolean memeTexte(Object v,String attendu) {
        return v instanceof String s && LecteurBilan.cle(s).equals(LecteurBilan.cle(attendu));
    }

    static boolean appliquer(JdbcTemplate db,long id, ChampsHistoriques.Champ champ) {
        for (var c : COLONNES) {
            if (!c.cle().equals(champ.cle())) continue;
            if (db.update("update "+c.table+" set "+c.colonne+"=? where "+c.filtre,champ.proposee(),id)!=1)
                throw new IllegalStateException("Champ cible introuvable : "+c.cle());
            return true;
        }
        return false;
    }
}
