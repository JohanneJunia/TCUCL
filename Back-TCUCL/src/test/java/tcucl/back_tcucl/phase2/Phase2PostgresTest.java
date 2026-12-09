package tcucl.back_tcucl.phase2;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import tcucl.back_tcucl.dto.onglet.dechet.DechetOngletDto;
import tcucl.back_tcucl.dto.onglet.energie.EnergieOngletDto;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.manager.impl.FacteurEmissionManagerImpl;
import tcucl.back_tcucl.manager.impl.onglet.DechetOngletManagerImpl;
import tcucl.back_tcucl.manager.impl.onglet.EnergieOngletManagerImpl;
import tcucl.back_tcucl.repository.CategorieDechetRepository;
import tcucl.back_tcucl.repository.FacteurEmissionRepository;
import tcucl.back_tcucl.service.impl.FacteurEmissionServiceImpl;
import tcucl.back_tcucl.service.impl.onglet.DechetOngletServiceImpl;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {
        "spring.datasource.url=${TCUCL_TEST_JDBC_URL}",
        "spring.datasource.username=${TCUCL_TEST_DB_USER:postgres}",
        "spring.datasource.password=${TCUCL_TEST_DB_PASSWORD:postgres}",
        "spring.flyway.baseline-on-migrate=false",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnabledIfEnvironmentVariable(named = "TCUCL_TEST_JDBC_URL", matches = "jdbc:postgresql:.+")
@Import({FacteurEmissionManagerImpl.class, FacteurEmissionServiceImpl.class,
        DechetOngletManagerImpl.class, DechetOngletServiceImpl.class, EnergieOngletManagerImpl.class})
class Phase2PostgresTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired TestEntityManager persistence;
    @Autowired FacteurEmissionRepository facteurs;
    @Autowired FacteurEmissionServiceImpl importFacteurs;
    @Autowired CategorieDechetRepository categories;
    @Autowired DechetOngletServiceImpl dechets;
    @Autowired EnergieOngletManagerImpl energie;

    @Test
    void ticket42_unNouvelImportNeRemplaceQueLeJeuDeSonAnnee() throws IOException {
        enregistrerFacteur(0, "Test historique", "Gaz", "kWh", 10f);
        importFacteurs.importFacteurEmissionFromExcel(classeurFacteurs(20), 2025);
        importFacteurs.importFacteurEmissionFromExcel(classeurFacteurs(30), 2027);
        importFacteurs.importFacteurEmissionFromExcel(classeurFacteurs(40), 2027);

        assertEquals(10f, facteurPour(2024), 0.001f);
        assertEquals(20f, facteurPour(2026), 0.001f);
        assertEquals(40f, facteurPour(2027), 0.001f);
    }

    @Test
    void tickets45_62_63_migrationSaisiePersistanceEtCalculDesCategories() {
        jdbc.update("insert into annee (id, annee_valeur) values (?, ?)", -425L, 2026);
        for (long id : new long[]{-11L, -12L, -13L, -14L, -15L}) {
            jdbc.update("insert into dechet (id, quantite_tonne, valeur_enum_traitement) values (?, 0, 0)", id);
        }
        jdbc.update("""
                insert into dechet_onglet (id, annee_id, ordures_menageres_id, cartons_id, verre_id, metaux_id, textile_id)
                values (-426, -425, -11, -12, -13, -14, -15)
                """);
        jdbc.update("insert into categorie_dechet (code, categorie, traitement) values ('TEST_EXT', 'Catégorie test', 'Traitement test')");
        assertEquals("Biodéchets", categories.findById("BIO_COMPOST").orElseThrow().getCategorie());
        assertEquals("Déchets dangereux", categories.findById("DANG_INCIN").orElseThrow().getCategorie());

        var quantites = Map.of("BIO_COMPOST", 2d, "DANG_INCIN", 3d, "TEST_EXT", 4d);
        for (String code : quantites.keySet()) {
            var categorie = categories.findById(code).orElseThrow();
            enregistrerFacteur(2026, categorie.getCategorie(), categorie.getTraitement(), "produit", 100f);
            enregistrerFacteur(2026, categorie.getCategorie(), categorie.getTraitement(), "evite", 20f);
        }
        var dto = new DechetOngletDto();
        dto.quantites = quantites;
        dechets.updateDechetOngletPartiel(-426L, dto);
        persistence.flush();
        persistence.clear();

        assertEquals(quantites, dechets.getDechetOngletById(-426L).getQuantites());
        var resultat = dechets.getDechetResultat(-426L);
        assertEquals(0.9f, resultat.getTotalProduit(), 0.0001f);
        assertEquals(0.18f, resultat.getTotalEvite(), 0.0001f);
    }

    @Test
    void ticket37_zeroExpliciteRemplaceLaValeurEtChampAbsentEstPreserve() {
        jdbc.update("insert into energie_onglet (id, est_termine, conso_gaz, conso_eau) values (-437, false, 120, 45)");
        var patch = new EnergieOngletDto();
        patch.setEstTermine(false);
        patch.setConsoGaz(0f);
        energie.updateEnergieOngletPartiel(-437L, patch);
        persistence.flush();
        persistence.clear();

        var onglet = energie.getEnergieOngletById(-437L);
        assertEquals(0f, onglet.getConsoGaz(), 0.001f);
        assertEquals(45f, onglet.getConsoEau(), 0.001f);
    }

    private float facteurPour(int annee) {
        return facteurs.findByCategorieAndTypeAndUnite(annee, "Test historique", "Gaz", "kWh")
                .orElseThrow().getFacteurEmission();
    }

    private void enregistrerFacteur(int annee, String categorie, String type, String unite, float valeur) {
        var facteur = new FacteurEmission();
        facteur.setAnneeValidite(annee);
        facteur.setCategorie(categorie);
        facteur.setType(type);
        facteur.setUnite(unite);
        facteur.setFacteurEmission(valeur);
        facteurs.saveAndFlush(facteur);
    }

    private MockMultipartFile classeurFacteurs(int valeur) throws IOException {
        try (var workbook = new XSSFWorkbook(); var sortie = new ByteArrayOutputStream()) {
            var ligne = workbook.createSheet().createRow(3);
            ligne.createCell(0).setCellValue("Test historique");
            ligne.createCell(1).setCellValue("Gaz");
            ligne.createCell(2).setCellValue(valeur);
            ligne.createCell(3).setCellValue("kWh");
            workbook.write(sortie);
            return new MockMultipartFile("file", "facteurs.xlsx", "application/octet-stream", sortie.toByteArray());
        }
    }
}
