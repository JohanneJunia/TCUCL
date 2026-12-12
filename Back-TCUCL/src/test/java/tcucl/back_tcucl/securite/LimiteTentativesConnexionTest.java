package tcucl.back_tcucl.securite;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.exceptionPersonnalisee.TropDeTentativesConnexionException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class LimiteTentativesConnexionTest {
    /** Horloge réglable à la main. */
    static final class Horloge extends Clock {
        Instant t = Instant.parse("2026-12-12T10:00:00Z");
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return t; }
        void avancer(Duration d) { t = t.plus(d); }
    }

    private final Horloge horloge = new Horloge();
    private final LimiteTentativesConnexion limite =
            new LimiteTentativesConnexion(horloge, 5, 100, Duration.ofMinutes(15), Duration.ofMinutes(15));

    @Test
    void bloqueApresCinqEchecsPuisLibereApresLeDelai() {
        for (int i = 0; i < 4; i++) limite.echec("Admin@ucl.fr ", "10.0.0.1");
        assertDoesNotThrow(() -> limite.verifier("admin@ucl.fr", "10.0.0.1"));
        limite.echec("admin@ucl.fr", "10.0.0.1");
        var e = assertThrows(TropDeTentativesConnexionException.class, () -> limite.verifier("ADMIN@ucl.fr", "10.0.0.2"));
        assertEquals(900, e.getSecondesRestantes());
        horloge.avancer(Duration.ofMinutes(15));
        assertDoesNotThrow(() -> limite.verifier("admin@ucl.fr", "10.0.0.1"));
    }

    @Test
    void lesEchecsAnciensSortentDeLaFenetre() {
        for (int i = 0; i < 4; i++) limite.echec("a@ucl.fr", "ip");
        horloge.avancer(Duration.ofMinutes(16));
        limite.echec("a@ucl.fr", "ip");
        assertDoesNotThrow(() -> limite.verifier("a@ucl.fr", "ip"));
    }

    @Test
    void unSuccesRemetLeCompteurAZero() {
        for (int i = 0; i < 4; i++) limite.echec("a@ucl.fr", "ip");
        limite.succes("a@ucl.fr");
        limite.echec("a@ucl.fr", "ip");
        assertDoesNotThrow(() -> limite.verifier("a@ucl.fr", "ip"));
    }

    @Test
    void unBlocageNeTouchePasLesAutresComptes() {
        for (int i = 0; i < 5; i++) limite.echec("a@ucl.fr", "campus");
        assertThrows(TropDeTentativesConnexionException.class, () -> limite.verifier("a@ucl.fr", "campus"));
        assertDoesNotThrow(() -> limite.verifier("b@ucl.fr", "campus"));
    }

    @Test
    void lIpEstBloqueeAuSeuilHautSeulement() {
        for (int i = 0; i < 99; i++) limite.echec("compte" + i + "@ucl.fr", "1.2.3.4");
        assertDoesNotThrow(() -> limite.verifier("autre@ucl.fr", "1.2.3.4"));
        limite.echec("compte99@ucl.fr", "1.2.3.4");
        assertThrows(TropDeTentativesConnexionException.class, () -> limite.verifier("autre@ucl.fr", "1.2.3.4"));
    }
}
