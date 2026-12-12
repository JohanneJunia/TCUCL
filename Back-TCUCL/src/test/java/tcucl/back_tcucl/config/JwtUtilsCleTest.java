package tcucl.back_tcucl.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilsCleTest {
    @Test
    void sansCleConfigureeUneCleAleatoireDifferenteEstGeneree() {
        byte[] a = JwtUtils.cleDeSignature("", true);
        byte[] b = JwtUtils.cleDeSignature(null, true);
        assertTrue(a.length >= JwtUtils.TAILLE_MINIMALE_CLE);
        assertFalse(java.util.Arrays.equals(a, b));
    }

    @Test
    void laCleEstObligatoireHorsDeveloppement() {
        assertThrows(IllegalStateException.class, () -> JwtUtils.cleDeSignature("", false));
    }

    @Test
    void laCleDExemplePublieeEstRefusee() {
        var e = assertThrows(IllegalStateException.class, () -> JwtUtils.cleDeSignature(JwtUtils.CLE_PUBLIEE, false));
        assertTrue(e.getMessage().contains("publiée"));
    }

    @Test
    void uneCleTropCourteEstRefusee() {
        assertThrows(IllegalStateException.class, () -> JwtUtils.cleDeSignature("change-me", false));
    }

    @Test
    void uneCleValideEstUtiliseeTelleQuelle() {
        String cle = "a".repeat(64);
        assertArrayEquals(cle.getBytes(java.nio.charset.StandardCharsets.UTF_8), JwtUtils.cleDeSignature(" " + cle + " ", false));
    }
}
