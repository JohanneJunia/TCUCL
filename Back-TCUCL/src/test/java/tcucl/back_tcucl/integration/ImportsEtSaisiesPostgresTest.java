package tcucl.back_tcucl.integration;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmissionParametre;
import tcucl.back_tcucl.entity.onglet.energie.enums.EnumEnergie_UniteGaz;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.HttpHeaders.CONTENT_DISPOSITION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named = "TCUCL_TEST_JDBC_URL", matches = "jdbc:postgresql:.+")
class ImportsEtSaisiesPostgresTest extends SupportParcoursPostgres {

    @Test
    @Transactional
    void i02_importHttpAccepteLeMultipartEtExigeLAnnee() throws Exception {
        String admin = creerCompte(entites.saveAndFlush(nouvelleEntite(2094)), true);
        String categorie = "Import HTTP " + UUID.randomUUID();
        var fichier = classeur("facteurs.xlsx",
                feuille -> ligneFacteur(feuille.createRow(3), categorie, "Gaz").setCellValue(41));
        String url = "/api/parametre/import-facteurs-emission";

        mvc.perform(multipart(url).file(fichier).param("annee", "9998").header(AUTHORIZATION, admin))
                .andExpect(status().isOk());
        relireDepuisPostgres();
        assertThat(jdbc.queryForObject("""
                select facteur_emission from facteurs_emission where annee_validite = 9998 and categorie = ?
                """, Float.class, categorie)).isEqualTo(41f);
        mvc.perform(multipart(url).file(fichier).header(AUTHORIZATION, admin))
                .andExpect(status().isBadRequest());
    }

    @Test
    void i03_unDoublonDansLeClasseurAnnuleToutLeRemplacement() throws IOException {
        int annee = anneeLibrePourImport();
        String categorie = "Doublon " + UUID.randomUUID();
        var initial = classeur("facteurs.xlsx",
                feuille -> ligneFacteur(feuille.createRow(3), categorie, "Gaz").setCellValue(40));
        var doublon = classeur("facteurs.xlsx", feuille -> {
            ligneFacteur(feuille.createRow(3), categorie, "Gaz").setCellValue(99);
            ligneFacteur(feuille.createRow(4), categorie, "Gaz").setCellValue(25);
        });
        facteurs.importFacteurEmissionFromExcel(initial, annee);
        try {
            assertThatThrownBy(() -> facteurs.importFacteurEmissionFromExcel(doublon, annee))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Doublon");
            assertThat(jdbc.queryForList("""
                    select facteur_emission from facteurs_emission where annee_validite = ? and categorie = ?
                    """, Float.class, annee, categorie)).containsExactly(40f);
        } finally {
            jdbc.update("delete from facteurs_emission where annee_validite = ? and categorie = ?", annee, categorie);
        }
    }

    @Test
    @Transactional
    void i04_unFacteurAbsentDuJeuRecentEstDetectableCommeManquant() {
        var categorie = "Jeu incomplet " + UUID.randomUUID();
        insererFacteur(9960, categorie, "Gaz", "kWh", 10f);
        insererFacteur(9961, categorie, "Bois", "kWh", 20f);

        assertThat(facteurs.findByCategorieAndTypeAndUnite(9960, categorie, "Gaz", "kWh").getId())
                .isNotNull();
        var absent = facteurs.findByCategorieAndTypeAndUnite(9961, categorie, "Gaz", "kWh");
        assertThat(absent.getId()).isNull();
        assertThat(absent.getFacteurEmission()).isZero();
    }

    @Test
    @Transactional
    void i14_lesCategoriesEtLaQuantiteZeroSontReluesParLApi() throws Exception {
        var entite = entites.saveAndFlush(nouvelleEntite(2094));
        String autorisation = creerCompte(entite, false);
        long id = entite.getAnnees().get(0).getDechetOnglet().getId();
        String url = "/api/dechetOnglet/" + id;

        mvc.perform(get(url).header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories[?(@.code == 'BIO_COMPOST')].traitement").value(
                        org.hamcrest.Matchers.contains("Compostage")));
        miseAJourJson(url, autorisation, "{\"quantites\":{\"BIO_COMPOST\":2}}");
        miseAJourJson(url, autorisation, "{\"quantites\":{\"BIO_COMPOST\":0}}");
        relireDepuisPostgres();
        mvc.perform(get(url).header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk()).andExpect(jsonPath("$.quantites.BIO_COMPOST").value(0.0));
    }

    @Test
    @Transactional
    void i15_unFacteurDeDechetAbsentDonneUneErreurExplicite() throws Exception {
        var entite = nouvelleEntite(9977);
        var dechets = entite.getAnnees().get(0).getDechetOnglet();
        dechets.getQuantites().put("BIO_COMPOST", 1d);
        entites.saveAndFlush(entite);
        insererFacteur(9977, "Biodéchets", "Compostage", "produit", 300f);
        String autorisation = creerCompte(entite, false);
        relireDepuisPostgres();

        var reponse = mvc.perform(get("/api/dechetOnglet/{id}/resultat", dechets.getId())
                        .header(AUTHORIZATION, autorisation)).andReturn().getResponse();
        assertThat(reponse.getStatus()).isBetween(400, 599);
        assertThat(reponse.getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .contains("Biodéchets / Compostage / evite");
    }

    @Test
    @Transactional
    void i16_laRestaurationSaisieEntreDansLaSyntheseEtLeChangementDeMethodeLaRetire() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(
                java.util.Arrays.stream(tcucl.back_tcucl.entity.onglet.achat.enums.EnumAchatRestauration_Methode.values())
                        .anyMatch(methode -> methode.name().equals("BILAN_CARBONE")),
                "Le backend doit intégrer la saisie BILAN_CARBONE et la migration V3");
        var entite = entites.saveAndFlush(nouvelleEntite(2094));
        String autorisation = creerCompte(entite, false);
        String achat = "/api/achatOnglet/" + entite.getAnnees().get(0).getAchatOnglet().getId();
        String synthese = "/api/synthese-eges/" + entite.getId();

        miseAJourJson(achat, autorisation,
                "{\"achatRestauration\":{\"methode\":\"BILAN_CARBONE\",\"bilanCarboneTotal\":3.5}}");
        relireDepuisPostgres();
        mvc.perform(get(achat).header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk()).andExpect(jsonPath("$.achatRestauration.bilanCarboneTotal").value(3.5));
        mvc.perform(get(synthese).param("annee", "2094").header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk()).andExpect(jsonPath("$.achatGlobal").value(3.5));
        miseAJourJson(achat, autorisation, "{\"achatRestauration\":{\"methode\":\"METHODE_RAPIDE\"}}");
        relireDepuisPostgres();
        mvc.perform(get(synthese).param("annee", "2094").header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk()).andExpect(jsonPath("$.achatGlobal").value(0.0));
    }

    @Test
    @Transactional
    void i17_i18_lePatchAchatsRouvreLOngletSansEffacerLesAutresChamps() throws Exception {
        var entite = nouvelleEntite(2094);
        var annee = entite.getAnnees().get(0);
        annee.getOnglets().forEach(onglet -> onglet.setEstTermine(true));
        var achats = annee.getAchatOnglet();
        achats.setNote("Note d'origine");
        achats.getAchatRestauration().setNombreRepasServisRepasMoyen(25);
        entites.saveAndFlush(entite);
        String autorisation = creerCompte(entite, false);
        String etat = "/api/general/" + entite.getId() + "/estTermineAnnee/2094";
        String chemin = "$['" + achats.getId() + "']";

        mvc.perform(get(etat).header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk()).andExpect(jsonPath(chemin).value(true));
        miseAJourJson("/api/achatOnglet/" + achats.getId(), autorisation,
                "{\"estTermine\":false,\"achatRestauration\":{\"nombreRepasServisRepasMoyen\":0}}");
        relireDepuisPostgres();

        mvc.perform(get(etat).header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk()).andExpect(jsonPath(chemin).value(false));
        var achatsRelus = annee(entite.getId(), 2094).getAchatOnglet();
        assertThat(achatsRelus.getNote()).isEqualTo("Note d'origine");
        assertThat(achatsRelus.getAchatRestauration().getNombreRepasServisRepasMoyen()).isZero();
    }

    @Test
    @Transactional
    void i19_leCycleDeVieDUnVehiculeActualiseLeTotalEtSupprimeSaLigne() throws Exception {
        var entite = entites.saveAndFlush(nouvelleEntite(2094));
        String autorisation = creerCompte(entite, false);
        String url = "/api/vehiculeOnglet/" + entite.getAnnees().get(0).getVehiculeOnglet().getId();
        mvc.perform(post(url + "/vehicule").header(AUTHORIZATION, autorisation).contentType(APPLICATION_JSON)
                        .content("""
                                {"modeleOuImmatriculation":"Test","typeVehicule":"VEHICULE_ELECTRIQUE",
                                 "nombreVehiculesIdentiques":1,"nombreKilometresParVoitureMoyen":1000}
                                """)).andExpect(status().isOk());
        relireDepuisPostgres();
        long vehicule = annee(entite.getId(), 2094).getVehiculeOnglet().getVehiculeList().get(0).getId();
        verifierTotalVehicules(url, autorisation, 0.118);

        miseAJourJson(url + "/vehicule/" + vehicule, autorisation, "{\"nombreVehiculesIdentiques\":2}");
        relireDepuisPostgres();
        verifierTotalVehicules(url, autorisation, 0.236);

        mvc.perform(delete(url + "/vehicule/" + vehicule).header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk());
        relireDepuisPostgres();
        verifierTotalVehicules(url, autorisation, 0.0);
        assertThat(jdbc.queryForObject("select count(*) from vehicule where id = ?", Long.class, vehicule)).isZero();
    }

    @Test
    @Transactional
    void i20_lesMemesSaisiesUtilisentLeJeuAnnuelPourLenergieEtLesDechets() throws Exception {
        var entite = nouvelleEntite(9980);
        entite.addAnnee(new Annee(9981));
        for (var annee : entite.getAnnees()) {
            annee.getEnergieOnglet().setConsoGaz(120f);
            annee.getEnergieOnglet().setUniteGaz(EnumEnergie_UniteGaz.MWH_PCS);
            annee.getDechetOnglet().getQuantites().put("BIO_COMPOST", 10d);
            int multiplicateur = annee.getAnneeValeur() - 9979;
            insererFacteur(annee.getAnneeValeur(), FacteurEmissionParametre.ENERGIE,
                    FacteurEmissionParametre.ENERGIE_.GAZ, EnumEnergie_UniteGaz.MWH_PCS.getLibelle(), 100f * multiplicateur);
            insererFacteur(annee.getAnneeValeur(), "Biodéchets", "Compostage", "produit", 300f * multiplicateur);
            insererFacteur(annee.getAnneeValeur(), "Biodéchets", "Compostage", "evite", 200f * multiplicateur);
        }
        entites.saveAndFlush(entite);
        String autorisation = creerCompte(entite, false);
        relireDepuisPostgres();

        for (int annee : new int[]{9980, 9981}) {
            int multiplicateur = annee - 9979;
            mvc.perform(get("/api/synthese-eges/{id}", entite.getId()).param("annee", String.valueOf(annee))
                            .header(AUTHORIZATION, autorisation))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.energieGlobal").value(12.0 * multiplicateur))
                    .andExpect(jsonPath("$.dechetGlobal").value(3.0 * multiplicateur))
                    .andExpect(jsonPath("$.emissionEvitee").value(2.0 * multiplicateur));
        }
    }

    @Test
    @Transactional
    void i22_lexportExcelRetrouveLesMemesValeursEtUnitesQueLaSynthese() throws Exception {
        var entite = nouvelleEntite(9982);
        var bilan = entite.getAnnees().get(0);
        bilan.getGeneralOnglet().setNbEtudiant(80);
        bilan.getGeneralOnglet().setNbSalarie(20);
        bilan.getEnergieOnglet().setConsoGaz(120f);
        bilan.getEnergieOnglet().setUniteGaz(EnumEnergie_UniteGaz.MWH_PCS);
        entites.saveAndFlush(entite);
        insererFacteur(9982, FacteurEmissionParametre.ENERGIE, FacteurEmissionParametre.ENERGIE_.GAZ,
                EnumEnergie_UniteGaz.MWH_PCS.getLibelle(), 100f);
        String autorisation = creerCompte(entite, false);
        relireDepuisPostgres();
        String url = "/api/synthese-eges/" + entite.getId();

        var synthese = json.readTree(mvc.perform(get(url).param("annee", "9982").header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
        var fichier = mvc.perform(get(url + "/export-excel").param("annee", "9982").header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk()).andExpect(header().exists(CONTENT_DISPOSITION))
                .andReturn().getResponse().getContentAsByteArray();

        try (var classeur = new XSSFWorkbook(new ByteArrayInputStream(fichier))) {
            var feuille = classeur.getSheet("Synthèse par poste");
            assertThat(feuille.getRow(2).getCell(1).getStringCellValue()).isEqualTo("9981-9982");
            assertThat(synthese.path("bilanCarboneTotalGlobal").asDouble()).isEqualTo(12.0);
            assertThat(synthese.path("bilanCarboneTotalParUsager").asDouble()).isEqualTo(120.0);
            Row total = ligneExcel(feuille, "Bilan carbone total");
            assertThat(total.getCell(1).getNumericCellValue()).isEqualTo(synthese.path("bilanCarboneTotalGlobal").asDouble());
            assertThat(total.getCell(2).getNumericCellValue()).isEqualTo(synthese.path("bilanCarboneTotalParUsager").asDouble());
        }
    }

    @Test
    @Transactional
    void i02_unImportAvecUneAnneeInvalideOuUnFichierIllisibleDoitRenvoyer400() throws Exception {
        String admin = creerCompte(entites.saveAndFlush(nouvelleEntite(2094)), true);
        String url = "/api/parametre/import-facteurs-emission";
        var classeurValide = classeur("facteurs.xlsx",
                feuille -> ligneFacteur(feuille.createRow(3), "Invalide", "Gaz").setCellValue(41));
        var invalide = new MockMultipartFile("file", "facteurs.xlsx", "application/octet-stream", new byte[]{1, 2, 3});
        var vide = classeur("facteurs.xlsx", feuille -> {});

        assertAll("Réponses d'import",
                () -> mvc.perform(multipart(url).file(classeurValide).param("annee", "1899")
                                .header(AUTHORIZATION, admin)).andExpect(status().isBadRequest()),
                () -> mvc.perform(multipart(url).file(invalide).param("annee", "9999")
                                .header(AUTHORIZATION, admin)).andExpect(status().isBadRequest()),
                () -> mvc.perform(multipart(url).file(vide).param("annee", "9999")
                                .header(AUTHORIZATION, admin)).andExpect(status().isBadRequest()));
    }

    @Test
    @Transactional
    void i14_uneQuantiteNegativeEstRefuseeSansRemplacerLaValeurExistante() throws Exception {
        var entite = nouvelleEntite(2094);
        var dechets = entite.getAnnees().get(0).getDechetOnglet();
        dechets.getQuantites().put("BIO_COMPOST", 2d);
        entites.saveAndFlush(entite);
        String autorisation = creerCompte(entite, false);
        String url = "/api/dechetOnglet/" + dechets.getId();

        assertAll("Refus et conservation",
                () -> mvc.perform(patch(url).header(AUTHORIZATION, autorisation).contentType(APPLICATION_JSON)
                                .content("{\"quantites\":{\"BIO_COMPOST\":-1}}"))
                        .andExpect(status().is4xxClientError()),
                () -> {
                    relireDepuisPostgres();
                    assertThat(annee(entite.getId(), 2094).getDechetOnglet().getQuantites())
                            .containsEntry("BIO_COMPOST", 2d);
                });
    }

    @Test
    @Transactional
    void i14_unCodeInconnuEstRefuseParLaContrainteDeReference() {
        var entite = entites.saveAndFlush(nouvelleEntite(2094));
        long id = entite.getAnnees().get(0).getDechetOnglet().getId();

        assertThatThrownBy(() -> jdbc.update("""
                insert into dechet_quantite (onglet_id, code, tonnes) values (?, 'CATEGORIE_INCONNUE', 2)
                """, id)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class)
                .hasStackTraceContaining("dechet_quantite_code_fkey");
    }
    @Test
    @Transactional
    void i42_apercuEtConfirmationIsolentLesReferentielsAnnuels() throws Exception {
        String admin = creerCompte(entites.saveAndFlush(nouvelleEntite(2094)), true);
        String url = "/api/parametre/import-facteurs-emission";
        var f2024 = classeur("facteurs-2024.xlsx", feuille -> {
            ligneFacteur(feuille.createRow(3), "Test annuel", "Gaz").setCellValue(10);
            ligneFacteur(feuille.createRow(4), "Test annuel", "Bois").setCellValue(20);
        });
        var f2025 = classeur("facteurs-2025.xlsx",
                feuille -> ligneFacteur(feuille.createRow(3), "Test annuel", "Gaz").setCellValue(99));
        facteurs.importFacteurEmissionFromExcel(f2024, 9930);
        facteurs.importFacteurEmissionFromExcel(f2025, 9932);
        mvc.perform(get(url + "/9931").header(AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.nombreFacteurs").value(0))
                .andExpect(jsonPath("$.anneeEffective").value(9930));
        mvc.perform(get(url + "/9930").header(AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fichier.nom").value("facteurs-2024.xlsx"));

        var nouveau = classeur("correction.xlsx", feuille -> {
            ligneFacteur(feuille.createRow(3), "Test annuel", "Gaz").setCellValue(15);
            ligneFacteur(feuille.createRow(4), "Test annuel", "Solaire").setCellValue(25);
        });
        var resultat = mvc.perform(multipart(url + "/apercu").file(nouveau)
                        .param("annee", "9930").header(AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ajouts").value(1))
                .andExpect(jsonPath("$.modifications").value(1))
                .andExpect(jsonPath("$.suppressions").value(1))
                .andExpect(jsonPath("$.differences[0].ancienneValeur").value(10.0))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(jdbc.queryForObject("select facteur_emission from facteurs_emission where annee_validite=9930 and type='Gaz'", Float.class)).isEqualTo(10f);
        String empreinte = json.readTree(resultat).path("empreinte").asText();
        mvc.perform(multipart(url + "/confirmer").file(nouveau).param("annee", "9930")
                        .param("empreinte", empreinte).header(AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fichier.nom").value("correction.xlsx"));
        assertThat(jdbc.queryForList("select facteur_emission from facteurs_emission where annee_validite=9930 order by type", Float.class))
                .containsExactly(15f, 25f);
        assertThat(jdbc.queryForObject("select facteur_emission from facteurs_emission where annee_validite=9932", Float.class)).isEqualTo(99f);
        assertThat(jdbc.queryForObject("select contenu from facteur_import_annuel where annee=9930", byte[].class))
                .containsExactly(nouveau.getBytes());
        assertThat(facteurs.findByCategorieAndTypeAndUnite(9931, "Test annuel", "Gaz", "kWh").getFacteurEmission()).isEqualTo(15f);
    }

    @Test
    @Transactional
    void i42_refuseUnApercuPerimeEtProtegeLesEndpoints() throws Exception {
        var entite = entites.saveAndFlush(nouvelleEntite(2094));
        String admin = creerCompte(entite, true);
        String utilisateur = creerCompte(entite, false);
        String url = "/api/parametre/import-facteurs-emission";
        var fichier = classeur("facteurs.xlsx",
                feuille -> ligneFacteur(feuille.createRow(3), "Test concurrence", "Gaz").setCellValue(41));
        mvc.perform(get(url + "/9934").header(AUTHORIZATION, utilisateur)).andExpect(status().isForbidden());
        mvc.perform(multipart(url + "/apercu").file(fichier).param("annee", "9934")
                .header(AUTHORIZATION, utilisateur)).andExpect(status().isForbidden());
        var resultat = mvc.perform(multipart(url + "/apercu").file(fichier).param("annee", "9934")
                        .header(AUTHORIZATION, admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        String empreinte = json.readTree(resultat).path("empreinte").asText();
        facteurs.importFacteurEmissionFromExcel(fichier, 9934);
        mvc.perform(multipart(url).file(fichier).param("annee", "9934").header(AUTHORIZATION, admin))
                .andExpect(status().isConflict());
        mvc.perform(multipart(url + "/confirmer").file(fichier).param("annee", "9934")
                        .param("empreinte", empreinte).header(AUTHORIZATION, admin))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("select count(*) from facteurs_emission where annee_validite=9934", Integer.class)).isEqualTo(1);
    }

    private void verifierTotalVehicules(String url, String autorisation, double attendu) throws Exception {
        var resultat = mvc.perform(get(url + "/resultat").header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(json.readTree(resultat).path("totalEmissionGES").asDouble()).isCloseTo(attendu, within(0.0001));
    }

    private Row ligneExcel(Sheet feuille, String libelle) {
        var formateur = new DataFormatter();
        for (Row ligne : feuille) {
            if (ligne.getCell(0) != null && libelle.equals(formateur.formatCellValue(ligne.getCell(0)))) {
                return ligne;
            }
        }
        throw new AssertionError("Ligne absente de l'export : " + libelle);
    }


    @Test
    @Transactional
    void lot2_effacementJsonEstPersisteSansChangerLesChampsOmis() throws Exception {
        var entite = nouvelleEntite(9976);
        var bilan = entite.getAnnees().get(0);
        bilan.getEnergieOnglet().setConsoGaz(120f);
        bilan.getEnergieOnglet().setConsoEau(45f);
        entites.saveAndFlush(entite);
        String autorisation = creerCompte(entite, false);
        Long id = bilan.getEnergieOnglet().getId();
        relireDepuisPostgres();
        mvc.perform(patch("/api/energieOnglet/{id}", id).header(AUTHORIZATION, autorisation)
                .contentType(APPLICATION_JSON).content("{\"consoGaz\":null}"))
                .andExpect(status().isOk());
        relireDepuisPostgres();
        assertThat(jdbc.queryForObject("select conso_gaz from energie_onglet where id=?", Float.class, id)).isEqualTo(0f);
        assertThat(jdbc.queryForObject("select conso_eau from energie_onglet where id=?", Float.class, id)).isEqualTo(45f);
    }

    @Test
    void lot2_jetonInvalideNeRevelePasDeDiagnosticTechnique() throws Exception {
        mvc.perform(get("/api/energieOnglet/1").header(AUTHORIZATION, "Bearer jeton-invalide"))
                .andExpect(status().isUnauthorized())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string("Authentification invalide ou expirée."));
    }
}
