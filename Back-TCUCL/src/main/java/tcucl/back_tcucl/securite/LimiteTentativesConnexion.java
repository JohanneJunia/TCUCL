package tcucl.back_tcucl.securite;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tcucl.back_tcucl.exceptionPersonnalisee.TropDeTentativesConnexionException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limite les échecs de connexion pour freiner les essais de mots de passe en série.
 * <ul>
 *   <li>par adresse e-mail : après {@code maxEchecs} échecs en {@code fenetre}, l'adresse est bloquée
 *   pendant {@code blocage} (un succès remet le compteur à zéro) ;</li>
 *   <li>par adresse IP : seuil bien plus haut, car tout un campus peut sortir sur Internet par la même IP.</li>
 * </ul>
 * Les adresses inconnues sont comptées comme les autres, pour ne pas révéler quels comptes existent.
 * L'état est en mémoire : il est perdu au redémarrage, ce qui suffit pour une instance unique.
 */
@Component
public class LimiteTentativesConnexion {
    private static final Logger log = LoggerFactory.getLogger(LimiteTentativesConnexion.class);
    private static final int NETTOYAGE_AU_DELA = 10_000;

    private final Clock horloge;
    private final int maxEchecs;
    private final int maxEchecsParIp;
    private final Duration fenetre;
    private final Duration blocage;
    private final Map<String, Suivi> parEmail = new ConcurrentHashMap<>();
    private final Map<String, Suivi> parIp = new ConcurrentHashMap<>();

    @Autowired
    public LimiteTentativesConnexion(@Value("${app.connexion.max-echecs:5}") int maxEchecs,
                                     @Value("${app.connexion.max-echecs-par-ip:100}") int maxEchecsParIp,
                                     @Value("${app.connexion.fenetre-minutes:15}") long fenetreMinutes,
                                     @Value("${app.connexion.blocage-minutes:15}") long blocageMinutes) {
        this(Clock.systemUTC(), maxEchecs, maxEchecsParIp, Duration.ofMinutes(fenetreMinutes), Duration.ofMinutes(blocageMinutes));
    }

    public LimiteTentativesConnexion(Clock horloge, int maxEchecs, int maxEchecsParIp, Duration fenetre, Duration blocage) {
        this.horloge = horloge;
        this.maxEchecs = maxEchecs;
        this.maxEchecsParIp = maxEchecsParIp;
        this.fenetre = fenetre;
        this.blocage = blocage;
    }

    /** Refuse la tentative si l'adresse e-mail ou l'IP est bloquée. */
    public void verifier(String email, String ip) {
        Instant maintenant = horloge.instant();
        long attente = Math.max(restant(parEmail.get(cle(email)), maintenant), restant(parIp.get(ip), maintenant));
        if (attente > 0) throw new TropDeTentativesConnexionException(attente);
    }

    public void echec(String email, String ip) {
        Instant maintenant = horloge.instant();
        if (enregistrer(parEmail, cle(email), maxEchecs, maintenant))
            log.warn("Connexion : compte temporairement bloqué après {} échecs.", maxEchecs);
        if (ip != null && enregistrer(parIp, ip, maxEchecsParIp, maintenant))
            log.warn("Connexion : adresse IP {} temporairement bloquée après {} échecs.", ip, maxEchecsParIp);
        nettoyer(maintenant);
    }

    public void succes(String email) {
        parEmail.remove(cle(email));
    }

    private static String cle(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private long restant(Suivi suivi, Instant maintenant) {
        if (suivi == null) return 0;
        synchronized (suivi) {
            if (suivi.bloqueJusqua == null || !maintenant.isBefore(suivi.bloqueJusqua)) return 0;
            // Arrondi au-dessus : on n'annonce jamais une attente plus courte que la réalité.
            return Math.max(1, (Duration.between(maintenant, suivi.bloqueJusqua).toMillis() + 999) / 1000);
        }
    }

    /** @return vrai si cet échec déclenche le blocage */
    private boolean enregistrer(Map<String, Suivi> table, String cle, int max, Instant maintenant) {
        if (max <= 0) return false;
        Suivi suivi = table.computeIfAbsent(cle, k -> new Suivi());
        synchronized (suivi) {
            Instant debut = maintenant.minus(fenetre);
            while (!suivi.echecs.isEmpty() && !suivi.echecs.peekFirst().isAfter(debut)) suivi.echecs.pollFirst();
            suivi.echecs.addLast(maintenant);
            if (suivi.echecs.size() >= max) {
                suivi.bloqueJusqua = maintenant.plus(blocage);
                suivi.echecs.clear();
                return true;
            }
            return false;
        }
    }

    private void nettoyer(Instant maintenant) {
        if (parEmail.size() + parIp.size() <= NETTOYAGE_AU_DELA) return;
        Instant debut = maintenant.minus(fenetre);
        for (Map<String, Suivi> table : java.util.List.of(parEmail, parIp)) {
            table.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    Suivi s = e.getValue();
                    boolean bloque = s.bloqueJusqua != null && maintenant.isBefore(s.bloqueJusqua);
                    boolean recent = !s.echecs.isEmpty() && s.echecs.peekLast().isAfter(debut);
                    return !bloque && !recent;
                }
            });
        }
    }

    private static final class Suivi {
        private final Deque<Instant> echecs = new ArrayDeque<>();
        private Instant bloqueJusqua;
    }
}
