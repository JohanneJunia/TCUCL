package tcucl.back_tcucl.exceptionPersonnalisee;

/** Trop d'échecs de connexion récents : la tentative est refusée sans vérifier le mot de passe. */
public class TropDeTentativesConnexionException extends RuntimeException {
    private final long secondesRestantes;

    public TropDeTentativesConnexionException(long secondesRestantes) {
        super("Trop de tentatives de connexion. Réessayez dans " + Math.max(1, (secondesRestantes + 59) / 60) + " minute(s).");
        this.secondesRestantes = secondesRestantes;
    }

    public long getSecondesRestantes() {
        return secondesRestantes;
    }
}
