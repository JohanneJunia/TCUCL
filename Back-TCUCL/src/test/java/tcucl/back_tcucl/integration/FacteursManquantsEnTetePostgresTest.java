package tcucl.back_tcucl.integration;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import tcucl.back_tcucl.service.impl.FacteursManquantsRequete;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Un résultat d'onglet calculé avec des facteurs absents (comptés pour 0) doit le signaler. */
class FacteursManquantsEnTetePostgresTest extends SupportParcoursPostgres {

    @Test
    @Transactional
    void leResultatDUnOngletSansReferentielSignaleLesFacteursAbsents() throws Exception {
        // Année sans aucun référentiel antérieur : tous les facteurs consultés sont absents.
        var entite = entites.saveAndFlush(nouvelleEntite(1901));
        long id = entite.getId();
        String token = "Bearer " + jwt.generateToken(nouveauCompte(entite, true, false).getEmail());
        long anneeId = annee(id, 1901).getId();
        long onglet = jdbc.queryForObject("select id from energie_onglet where annee_id=?", Long.class, anneeId);
        jdbc.update("update energie_onglet set conso_gaz=100 where id=?", onglet);
        relireDepuisPostgres();

        var reponse = mvc.perform(get("/api/energieOnglet/" + onglet + "/resultat").header(AUTHORIZATION, token))
                .andExpect(status().isOk()).andReturn().getResponse();

        String nombre = reponse.getHeader(FacteursManquantsRequete.ENTETE);
        assertNotNull(nombre, "En-tête des facteurs manquants absent");
        assertTrue(Integer.parseInt(nombre) > 0);
        String detail = URLDecoder.decode(reponse.getHeader(FacteursManquantsRequete.ENTETE_DETAIL), StandardCharsets.UTF_8);
        assertTrue(detail.contains("ENERGIE"), detail);
        assertTrue(detail.contains("(1901)"), detail);
    }

    @Test
    @Transactional
    void uneRequeteSansCalculNePortePasLEnTete() throws Exception {
        var entite = entites.saveAndFlush(nouvelleEntite(1901));
        String token = "Bearer " + jwt.generateToken(nouveauCompte(entite, true, false).getEmail());
        long onglet = jdbc.queryForObject("select id from energie_onglet where annee_id=?", Long.class,
                annee(entite.getId(), 1901).getId());
        var reponse = mvc.perform(get("/api/energieOnglet/" + onglet).header(AUTHORIZATION, token))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertNull(reponse.getHeader(FacteursManquantsRequete.ENTETE));
    }
}
