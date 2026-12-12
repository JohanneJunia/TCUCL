package tcucl.back_tcucl.service.impl;

/**
 * Postes du calcul EGES auxquels les avertissements sont rattachés.
 * Le libellé est affiché à l'utilisateur ; le rattachement, lui, ne dépend plus du texte du message.
 */
public enum PosteDiagnostic {
    GENERAL("Général"),
    FUGITIVES("Émissions fugitives"),
    ENERGIE("Énergie"),
    DOMICILE_TRAVAIL("Mobilité domicile-travail"),
    AUTRES_DEPLACEMENTS_FRANCE("Autres déplacements France"),
    MOBILITE_INTERNATIONALE("Mobilité internationale"),
    BATIMENTS_PARKINGS("Bâtiments et parkings"),
    NUMERIQUE("Numérique"),
    AUTRES_IMMOBILISATIONS("Autres immobilisations"),
    ACHATS("Achats"),
    DECHETS("Déchets"),
    TOTAL("Total"),
    SCOPES("Scopes");

    public final String libelle;

    PosteDiagnostic(String libelle) {
        this.libelle = libelle;
    }
}
