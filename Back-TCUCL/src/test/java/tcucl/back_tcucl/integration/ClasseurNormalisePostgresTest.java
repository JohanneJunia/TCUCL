package tcucl.back_tcucl.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;
import tcucl.back_tcucl.service.SyntheseEGESService;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Recette d'import avec un classeur constitué exclusivement de données fictives. */
class ClasseurNormalisePostgresTest extends SupportParcoursPostgres {
    private static final int ANNEE = 2024;

    @Autowired SyntheseEGESService syntheses;

    private byte[] classeur() throws Exception {
        try (var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
             var sortie = new java.io.ByteArrayOutputStream()) {
            var accueil = wb.createSheet("ACCUEIL");
            Object[][] valeurs = {
                {"Année", ANNEE}, {"Nom établissement", "Établissement fictif"},
                {"Nombre de salariés", 12}, {"Nombre d'étudiants", 123},
                {"Emissions fugitives", 0}, {"Energie", 4},
                {"Déplacements domicile - travail", 0}, {"Autres déplacements France", 0},
                {"Déplacements internationaux", 0}, {"Bâtiments, mobilier et parkings", 16},
                {"Numérique", 0}, {"Autres immobilisations", 0}, {"Achats", 0},
                {"Déchets", 0}, {"Bilan carbone totale", 20}
            };
            for (int i = 0; i < valeurs.length; i++) {
                var ligne = accueil.createRow(i);
                ligne.createCell(1).setCellValue((String) valeurs[i][0]);
                if (valeurs[i][1] instanceof Number nombre) {
                    ligne.createCell(2).setCellValue(nombre.doubleValue());
                } else {
                    ligne.createCell(2).setCellValue((String) valeurs[i][1]);
                }
            }

            for (String nom : java.util.List.of("ENERGIE", "EMISSIONS FUGITIVES", "MOBILITE DOM-TRAV",
                    "AUTRE MOB FR", "MOB INTERNATIO", "BATIMENTS", "PARKINGS", "AUTO", "NUMERIQUE",
                    "AUTRES IMMOB", "ACHATS", "DECHETS", "FACTEURS EMISSION")) {
                wb.createSheet(nom).createRow(0).createCell(0).setCellValue("Données de test");
            }

            var batiments = wb.getSheet("BATIMENTS");
            var titres = batiments.createRow(6);
            titres.createCell(0).setCellValue("Nom /adresse");
            titres.createCell(1).setCellValue("Date construction");
            titres.createCell(2).setCellValue("Date dernière grosse rénovation");
            titres.createCell(4).setCellValue("ACV bâtiment réalisée ?");
            titres.createCell(5).setCellValue("Emissions de GES réelles (TCO2e)");
            titres.createCell(6).setCellValue("Type de bâtiment");
            titres.createCell(7).setCellValue("Surface en m²");
            titres.createCell(9).setCellValue("Type de structure");
            var batiment = batiments.createRow(7);
            batiment.createCell(0).setCellValue("Bâtiment fictif");
            batiment.createCell(1).setCellValue("2020-01-01");
            batiment.createCell(4).setCellValue("Oui");
            batiment.createCell(5).setCellValue(16);
            batiment.createCell(7).setCellValue(100);

            wb.getSheet("NUMERIQUE").getRow(0).createCell(1)
                    .setCellErrorValue(org.apache.poi.ss.usermodel.FormulaError.REF.getCode());
            wb.write(sortie);
            return sortie.toByteArray();
        }
    }

    private JsonNode apercu(String url, MockMultipartFile fichier, String token) throws Exception {
        return json.readTree(mvc.perform(multipart(url + "/apercu").file(fichier).header(AUTHORIZATION, token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private String revision(long entiteId) {
        return jdbc.queryForObject("select revision::text from bilan_historique where entite_id=? and annee=?",
                String.class, entiteId, ANNEE);
    }

    @Test
    @Transactional
    void importerLeClasseurNormaliseConsulterPuisAnnulerSansPerte() throws Exception {
        byte[] bytes = classeur();
        var entite = entites.saveAndFlush(nouvelleEntite(2093));
        long id = entite.getId();
        // Administrateur de l'établissement (pas superadmin) : cas d'usage réel de l'import.
        String token = "Bearer " + jwt.generateToken(nouveauCompte(entite, true, false).getEmail());
        String url = "/api/historiques/" + id;
        var fichier = new MockMultipartFile("file", "classeur.xlsx", "application/octet-stream", bytes);

        // Un administrateur d'un autre établissement ne peut ni analyser ni importer.
        var autre = entites.saveAndFlush(nouvelleEntite(2093));
        String tokenAutre = "Bearer " + jwt.generateToken(nouveauCompte(autre, true, false).getEmail());
        mvc.perform(multipart(url + "/apercu").file(fichier).header(AUTHORIZATION, tokenAutre))
                .andExpect(status().isForbidden());

        // Aperçu : lecture sans erreur bloquante, année 2024 à créer, rien d'écrit en base.
        var a = apercu(url, fichier, token);
        assertEquals(ANNEE, a.path("bilan").path("annee").asInt());
        assertTrue(a.path("anneeACreer").asBoolean());
        assertEquals(0, a.path("bilan").path("erreurs").size(), a.path("bilan").path("erreurs").toString());
        assertTrue(a.path("champs").size() > 0, "Aucun champ transférable détecté");
        assertTrue(a.path("lignes").size() > 0, "Aucune ligne de liste détectée");
        assertEquals(0, jdbc.queryForObject("select count(*) from bilan_historique where entite_id=?", Integer.class, id));

        // Une empreinte périmée est refusée.
        mvc.perform(multipart(url + "/confirmer").file(fichier).param("empreinte", "perimee").header(AUTHORIZATION, token))
                .andExpect(status().isConflict());

        // Confirmation, puis refus du doublon.
        mvc.perform(multipart(url + "/confirmer").file(fichier).param("empreinte", a.path("empreinte").asText())
                .header(AUTHORIZATION, token)).andExpect(status().isCreated());
        relireDepuisPostgres();
        var reimport = apercu(url, fichier, token);
        assertTrue(reimport.path("existe").asBoolean());
        mvc.perform(multipart(url + "/confirmer").file(fichier).param("empreinte", reimport.path("empreinte").asText())
                .header(AUTHORIZATION, token)).andExpect(status().isConflict());

        // Données métier transférées et synthèse issue du classeur.
        long anneeId = annee(id, ANNEE).getId();
        assertEquals(12, jdbc.queryForObject("select nb_salarie from general_onglet where annee_id=?", Integer.class, anneeId));
        assertEquals(123, jdbc.queryForObject("select nb_etudiant from general_onglet where annee_id=?", Integer.class, anneeId));
        var synthese = syntheses.getSyntheseEGESResultat(id, ANNEE);
        assertTrue(synthese.isBilanHistorique());
        assertEquals(135, synthese.getEffectifTotal());
        assertEquals(20, synthese.getBilanCarboneTotalGlobal(), 0.001);
        assertEquals(16, synthese.getBatimentParkingGlobal(), 0.001);
        mvc.perform(get(url + "/" + ANNEE + "/source").header(AUTHORIZATION, token))
                .andExpect(status().isOk()).andExpect(content().bytes(bytes));

        // Dans cette recette, le recalcul incomplet ne peut pas remplacer l’archive.
        mvc.perform(get(url + "/" + ANNEE + "/recalcul").header(AUTHORIZATION, token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.source").value("ARCHIVE"));
        mvc.perform(put(url + "/" + ANNEE + "/source-synthese").param("source", "RECALCUL")
                .param("revision", revision(id)).header(AUTHORIZATION, token))
                .andExpect(status().isConflict());

        // Une donnée modifiée après l'import bloque la restauration, sans rien supprimer.
        jdbc.update("update general_onglet set nb_etudiant=124 where annee_id=?", anneeId);
        mvc.perform(delete(url + "/" + ANNEE).param("revision", revision(id)).param("annulerDonnees", "true")
                .header(AUTHORIZATION, token)).andExpect(status().isConflict());
        assertEquals(1, jdbc.queryForObject("select count(*) from bilan_historique where entite_id=?", Integer.class, id));

        // Valeur rétablie : l'annulation restaure les données d'avant l'import et supprime l'archive.
        jdbc.update("update general_onglet set nb_etudiant=123 where annee_id=?", anneeId);
        mvc.perform(delete(url + "/" + ANNEE).param("revision", revision(id)).param("annulerDonnees", "true")
                .header(AUTHORIZATION, token)).andExpect(status().isNoContent());
        assertEquals(0, jdbc.queryForObject("select count(*) from bilan_historique where entite_id=?", Integer.class, id));
        Integer etudiants = jdbc.queryForObject("select nb_etudiant from general_onglet where annee_id=?", Integer.class, anneeId);
        assertNotEquals(123, etudiants, "La valeur importée aurait dû être annulée");
        mvc.perform(get(url + "/" + ANNEE + "/source").header(AUTHORIZATION, token)).andExpect(status().isNotFound());

        // Réimport sur l'année existante : un champ vide (0) est proposé d'office, une saisie réelle jamais.
        jdbc.update("update general_onglet set nb_salarie=0, nb_etudiant=50 where annee_id=?", anneeId);
        var reimportAnnee = apercu(url, fichier, token);
        var sures = new java.util.ArrayList<String>();
        reimportAnnee.path("reprisesSures").forEach(x -> sures.add(x.asText()));
        assertTrue(sures.contains("SALARIES"), sures.toString());
        assertFalse(sures.contains("ETUDIANTS"), "50 étudiants saisis : pas de remplacement présélectionné");
    }

    @Test
    @Transactional
    void lesFacteursNonAmbigusDuClasseurSontAdoptesPourCeBilanSeulement() throws Exception {
        byte[] bytes;
        try (var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(classeur()));
             var sortie = new java.io.ByteArrayOutputStream()) {
            var f = wb.getSheet("FACTEURS EMISSION");
            String[][] lignes = {{"EMISSIONS FUGITIVES"}, {"R32", "100", "kgCO2e/kg de fuite fluide"},
                {"R407a", "300"}, {"R407a", "400"}, {"MOBILITE DOMICILE - TRAVAIL"}, {"Bus", "0.1", "kgCO2e/passager.km"}};
            for (int i = 0; i < lignes.length; i++) {
                var r = f.createRow(10 + i);
                r.createCell(0).setCellValue(lignes[i][0]);
                if (lignes[i].length > 1) r.createCell(1).setCellValue(Double.parseDouble(lignes[i][1]));
                if (lignes[i].length > 2) r.createCell(2).setCellValue(lignes[i][2]);
            }
            f.addMergedRegion(org.apache.poi.ss.util.CellRangeAddress.valueOf("C12:C14"));
            wb.write(sortie);
            bytes = sortie.toByteArray();
        }
        var entite = entites.saveAndFlush(nouvelleEntite(2093));
        long id = entite.getId();
        String token = "Bearer " + jwt.generateToken(nouveauCompte(entite, true, false).getEmail());
        String url = "/api/historiques/" + id;
        var fichier = new MockMultipartFile("file", "classeur.xlsx", "application/octet-stream", bytes);
        int referentiel = jdbc.queryForObject("select count(*) from facteurs_emission", Integer.class);

        var a = apercu(url, fichier, token);
        var adoptes = new java.util.ArrayList<String>();
        a.path("facteursClasseur").forEach(x -> adoptes.add(x.path("type").asText() + "=" + x.path("valeur").asDouble()));
        assertTrue(adoptes.contains("R32=100.0"), adoptes.toString());
        assertTrue(adoptes.stream().noneMatch(x -> x.startsWith("R407a")), "doublon contradictoire : arbitrage manuel");
        assertTrue(adoptes.stream().anyMatch(x -> x.startsWith("Bus=")), adoptes.toString());

        mvc.perform(multipart(url + "/confirmer").file(fichier).param("empreinte", a.path("empreinte").asText())
                .param("prioriteClasseur", "true").header(AUTHORIZATION, token)).andExpect(status().isCreated());
        var decisions = json.readTree(jdbc.queryForObject(
                "select facteurs_recalcul::text from bilan_historique where entite_id=? and annee=?", String.class, id, ANNEE));
        assertEquals(adoptes.size(), decisions.size());
        decisions.forEach(d -> assertFalse(d.path("prioritaire").asBoolean(), "un facteur lu ne remplace jamais le référentiel annuel"));
        assertEquals(referentiel, jdbc.queryForObject("select count(*) from facteurs_emission", Integer.class),
                "le référentiel partagé n'est pas modifié");
    }

    @Test
    @Transactional
    void unEntretienDejaPresentSousUnAutreNomNestPasAjouteUneSecondeFois() throws Exception {
        byte[] bytes;
        try (var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(classeur()));
             var sortie = new java.io.ByteArrayOutputStream()) {
            var b = wb.getSheet("BATIMENTS");
            String[] titres = {"Nom / adresse", "Type de travaux", "Date travaux", "ACV rénovation réalisée ?", null,
                "Type de bâtiment", "Surface concernée", "Durée d'amortissement"};
            var t = b.createRow(23);
            for (int c = 0; c < titres.length; c++) if (titres[c] != null) t.createCell(c).setCellValue(titres[c]);
            var l = b.createRow(24);   // ligne 25 du classeur, sans nom
            l.createCell(1).setCellValue("Chauffage, ventilation, climatisation");
            l.createCell(2).setCellValue("2024-09-01");
            l.createCell(3).setCellValue("Non");
            l.createCell(5).setCellValue("Enseignement");
            l.createCell(6).setCellValue(9343);
            l.createCell(7).setCellValue(5);
            wb.write(sortie);
            bytes = sortie.toByteArray();
        }
        var entite = entites.saveAndFlush(nouvelleEntite(2093));
        long id = entite.getId();
        String token = "Bearer " + jwt.generateToken(nouveauCompte(entite, true, false).getEmail());
        String url = "/api/historiques/" + id;
        var fichier = new MockMultipartFile("file", "classeur.xlsx", "application/octet-stream", bytes);
        var a = apercu(url, fichier, token);
        mvc.perform(multipart(url + "/confirmer").file(fichier).param("empreinte", a.path("empreinte").asText())
                .header(AUTHORIZATION, token)).andExpect(status().isCreated());
        relireDepuisPostgres();
        long anneeId = annee(id, ANNEE).getId();
        String compte = "select count(*) from entretien_courant e join batiment_onglet_associe_entretien j on j.entretien_id=e.id "
                + "join batiment_onglet o on o.id=j.batiment_onglet_id where o.annee_id=?";
        assertEquals(1, jdbc.queryForObject(compte, Integer.class, anneeId));
        // L'utilisateur renomme l'entretien : le complément ne doit pas le recréer sous le nom automatique.
        jdbc.update("update entretien_courant set nom_adresse='ALG' where nom_adresse like 'Entretien sans nom%'");
        relireDepuisPostgres();
        var c = json.readTree(mvc.perform(post(url + "/" + ANNEE + "/complement/apercu").header(AUTHORIZATION, token)
                .contentType("application/json").content("{}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        var statuts = new java.util.HashMap<String, String>();
        c.path("lignes").forEach(x -> statuts.put(x.path("source").asText(), x.path("statut").asText()));
        assertEquals("DEJA_PRESENT", statuts.get("BATIMENTS!A25"), statuts.toString());
        assertEquals(1, jdbc.queryForObject(compte, Integer.class, anneeId));
    }
}
