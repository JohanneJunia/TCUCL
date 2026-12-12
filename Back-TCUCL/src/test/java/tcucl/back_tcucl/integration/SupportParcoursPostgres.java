package tcucl.back_tcucl.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import tcucl.back_tcucl.config.JwtUtils;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.Entite;
import tcucl.back_tcucl.entity.Utilisateur;
import tcucl.back_tcucl.entity.onglet.mobInternationale.Voyage;
import tcucl.back_tcucl.entity.onglet.mobInternationale.enums.EnumMobInternationale_Pays;
import tcucl.back_tcucl.repository.EntiteRepository;
import tcucl.back_tcucl.repository.TrajectoireRepository;
import tcucl.back_tcucl.repository.UtilisateurRepository;
import tcucl.back_tcucl.repository.onglet.MobInternationalOngletRepository;
import tcucl.back_tcucl.service.EmailService;
import tcucl.back_tcucl.service.FacteurEmissionService;
import tcucl.back_tcucl.service.OutilSuiviService;
import tcucl.back_tcucl.service.TrajectoireService;
import tcucl.back_tcucl.service.impl.onglet.EmissionFugitiveOngletServiceImpl;
import tcucl.back_tcucl.service.MobInternationalOngletService;
import tcucl.back_tcucl.service.ParametreService;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.JWT_KEY=cle-fictive-reservee-aux-tests-tcucl-0123456789",
        "spring.datasource.url=${TCUCL_TEST_JDBC_URL}",
        "spring.datasource.username=${TCUCL_TEST_DB_USER:postgres}",
        "spring.datasource.password=${TCUCL_TEST_DB_PASSWORD:}",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "app.dev-mode=false",
        "app.superadmin.email=bootstrap@example.invalid"
})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "TCUCL_TEST_JDBC_URL", matches = "jdbc:postgresql:.+")
abstract class SupportParcoursPostgres {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager persistence;
    @Autowired TransactionTemplate transactions;
    @Autowired EntiteRepository entites;
    @Autowired UtilisateurRepository utilisateurs;
    @Autowired MobInternationalOngletRepository ongletsMobilite;
    @Autowired FacteurEmissionService facteurs;
    @Autowired MobInternationalOngletService mobilite;
    @Autowired ParametreService parametres;
    @Autowired JwtUtils jwt;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder encodeur;
    @Autowired TrajectoireService trajectoires;
    @Autowired TrajectoireRepository trajectoireRepository;
    @Autowired OutilSuiviService suivi;
    @Autowired EmissionFugitiveOngletServiceImpl fugitives;

    @MockitoBean EmailService email;

    protected int anneeLibrePourImport() {
        return jdbc.queryForObject("""
                select max(annee) from generate_series(9000, 9999) as candidat(annee)
                where not exists (select 1 from facteurs_emission f where f.annee_validite = candidat.annee)
                """, Integer.class);
    }

    protected void miseAJourJson(String url, String autorisation, String corps) throws Exception {
        mvc.perform(patch(url).header(AUTHORIZATION, autorisation).contentType(APPLICATION_JSON).content(corps))
                .andExpect(status().isOk());
    }

    protected Entite nouvelleEntite(int annee) {
        var entite = new Entite("Test " + UUID.randomUUID(), "Établissement");
        entite.addAnnee(new Annee(annee));
        return entite;
    }

    protected Annee annee(long entiteId, int annee) {
        return entites.findById(entiteId).orElseThrow().getAnnees().stream()
                .filter(a -> a.getAnneeValeur() == annee).findFirst().orElseThrow();
    }

    protected void relireDepuisPostgres() {
        persistence.flush();
        persistence.clear();
    }

    protected String creerCompte(Entite entite, boolean superadmin) {
        return "Bearer " + jwt.generateToken(nouveauCompte(entite, false, superadmin).getEmail());
    }

    protected Utilisateur nouveauCompte(Entite entite, boolean admin, boolean superadmin) {
        String adresse = UUID.randomUUID() + "@example.invalid";
        var utilisateur = new Utilisateur("Test", "Intégration", "inutilise", adresse,
                false, "USER", admin, superadmin, entite);
        utilisateur.setPasswordChangedAt(Instant.now().minusSeconds(60));
        return utilisateurs.saveAndFlush(utilisateur);
    }

    protected void insererFacteur(int annee, String categorie, String type, String unite, float valeur) {
        jdbc.update("""
                insert into facteurs_emission (annee_validite, categorie, type, unite, facteur_emission)
                values (?, ?, ?, ?, ?)
                """, annee, categorie, type, unite, valeur);
    }

    protected List<String> voyagesPersistes(long ongletId) {
        return ongletsMobilite.findById(ongletId).orElseThrow().getVoyages().stream()
                .map(v -> v.getPays().name() + "/" + v.getFormationContinueAvion() + "/" + v.getFormationContinueTrain())
                .toList();
    }

    protected static void ligneVoyage(Row ligne, String pays, int avion, int train) {
        ligne.createCell(0).setCellValue(pays);
        ligne.createCell(7).setCellValue(avion);
        ligne.createCell(8).setCellValue(train);
    }

    protected static Voyage voyage(EnumMobInternationale_Pays pays, int avion, int train) {
        return new Voyage(pays, 0, 0, 0, 0, 0, 0, avion, train);
    }

    protected static Cell ligneFacteur(Row ligne, String categorie, String type) {
        ligne.createCell(0).setCellValue(categorie);
        ligne.createCell(1).setCellValue(type);
        ligne.createCell(3).setCellValue("kWh");
        return ligne.createCell(2);
    }

    protected static MockMultipartFile classeur(String nom, Consumer<Sheet> ecriture)
            throws IOException {
        try (var classeur = new XSSFWorkbook(); var sortie = new ByteArrayOutputStream()) {
            ecriture.accept(classeur.createSheet());
            classeur.write(sortie);
            return new MockMultipartFile("file", nom,
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", sortie.toByteArray());
        }
    }
}
