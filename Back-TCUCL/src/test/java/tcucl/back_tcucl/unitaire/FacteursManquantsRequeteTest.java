package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.service.impl.FacteursManquantsRequete;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FacteursManquantsRequeteTest {
    @Test
    void leDetailEstEncodePourUnEnTeteEtLimite() {
        var facteurs = new LinkedHashSet<String>();
        for (int i = 0; i < 30; i++) facteurs.add("ÉNERGIE / Électricité + chauffage " + (100 + i) + " (2024)");
        String detail = FacteursManquantsRequete.detailEncode(facteurs);
        assertTrue(StandardCharsets.ISO_8859_1.newEncoder().canEncode(detail));
        assertFalse(detail.contains(" "));
        String[] parties = detail.split(";");
        assertEquals(20, parties.length);
        assertEquals("ÉNERGIE / Électricité + chauffage 100 (2024)", URLDecoder.decode(parties[0], StandardCharsets.UTF_8));
    }

    @Test
    void horsRequeteRienNEstRetenu() {
        FacteursManquantsRequete.fermer();
        assertEquals(Set.of(), FacteursManquantsRequete.lire());
    }
}
