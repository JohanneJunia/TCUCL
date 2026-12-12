package tcucl.back_tcucl.integration;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Après 5 mots de passe faux, le compte est bloqué 15 minutes, même avec le bon mot de passe. */
class ConnexionLimiteePostgresTest extends SupportParcoursPostgres {
    private static final String MOT_DE_PASSE = "Bon-Mdp-2026!";

    @org.springframework.beans.factory.annotation.Autowired
    org.springframework.security.crypto.password.PasswordEncoder encodeur;

    private tcucl.back_tcucl.entity.Utilisateur compteAvecMotDePasse(tcucl.back_tcucl.entity.Entite entite, boolean admin) {
        var compte = nouveauCompte(entite, admin, false);
        compte.setMdp(encodeur.encode(MOT_DE_PASSE));
        return utilisateurs.saveAndFlush(compte);
    }

    private String corps(String email, String mdp) throws Exception {
        return json.writeValueAsString(java.util.Map.of("email", email, "mdp", mdp));
    }

    @Test
    @Transactional
    void leCompteEstBloqueApresCinqEchecs() throws Exception {
        var entite = entites.saveAndFlush(nouvelleEntite(2094));
        var compte = compteAvecMotDePasse(entite, true);
        String email = compte.getEmail();

        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/connexion").contentType(MediaType.APPLICATION_JSON).content(corps(email, "Mauvais-mdp-" + i)))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/connexion").contentType(MediaType.APPLICATION_JSON).content(corps(email, MOT_DE_PASSE)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", org.hamcrest.Matchers.matchesPattern("(8[0-9]{2}|900)")));

        // Un autre compte reste utilisable.
        var autre = compteAvecMotDePasse(entite, false);
        mvc.perform(post("/api/auth/connexion").contentType(MediaType.APPLICATION_JSON).content(corps(autre.getEmail(), MOT_DE_PASSE)))
                .andExpect(status().isOk());
    }
}
