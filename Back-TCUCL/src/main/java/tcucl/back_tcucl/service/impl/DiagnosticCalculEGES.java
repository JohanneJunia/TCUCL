package tcucl.back_tcucl.service.impl;

import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;

/** Contexte synchrone limité à un calcul, restauré même en cas d'exception. */
public final class DiagnosticCalculEGES implements AutoCloseable {
    private static final ThreadLocal<DiagnosticCalculEGES> ACTUEL = new ThreadLocal<>();
    private final DiagnosticCalculEGES precedent;
    private final SyntheseEGESResultatDto resultat;
    private String poste = "Synthèse";

    DiagnosticCalculEGES(SyntheseEGESResultatDto resultat) {
        this.resultat = resultat;
        this.precedent = ACTUEL.get();
        ACTUEL.set(this);
    }

    static void poste(PosteDiagnostic poste) {
        poste(poste.libelle);
    }

    static void poste(String poste) {
        var contexte = ACTUEL.get();
        if (contexte != null) contexte.poste = poste;
    }

    public static void signaler(String message) {
        var contexte = ACTUEL.get();
        if (contexte != null)
            contexte.resultat.ajouterAvertissementPoste(contexte.poste, message);
    }

    static void facteur(int annee, String categorie, String type, String unite) {
        FacteursManquantsRequete.signaler(annee, categorie, type, unite);
        var c=ACTUEL.get();
        if(c!=null)c.resultat.ajouterFacteurManquant(new SyntheseEGESResultatDto.FacteurManquant(annee,categorie,type,unite));
        signaler("Facteur consulté absent ou invalide (" + annee + ") — " + categorie + " / " + type
                + (unite == null || unite.isBlank() ? "" : " / " + unite));
    }

    @Override
    public void close() {
        if (precedent == null) ACTUEL.remove();
        else ACTUEL.set(precedent);
    }
}
