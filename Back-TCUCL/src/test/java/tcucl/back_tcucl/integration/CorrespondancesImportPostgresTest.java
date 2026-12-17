package tcucl.back_tcucl.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;
import tcucl.back_tcucl.historique.AlignementModele;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Classeur fictif dont un onglet est décalé et un libellé reformulé : correspondance validée puis mémorisée. */
class CorrespondancesImportPostgresTest extends SupportParcoursPostgres {
    private static final String LIBELLE = "Électricité hors chauffage";

    private byte[] classeur() throws Exception {
        try (var wb = new XSSFWorkbook(); var sortie = new ByteArrayOutputStream()) {
            var accueil = wb.createSheet("ACCUEIL");
            Object[][] valeurs = {
                {"Année", 2024}, {"Nom établissement", "Établissement fictif"},
                {"Nombre de salariés", 12}, {"Nombre d'étudiants", 123},
                {"Emissions fugitives", 0}, {"Energie", 0}, {"Déplacements domicile - travail", 0},
                {"Autres déplacements France", 0}, {"Déplacements internationaux", 0},
                {"Bâtiments, mobilier et parkings", 0}, {"Numérique", 0}, {"Autres immobilisations", 0},
                {"Achats", 0}, {"Déchets", 0}, {"Bilan carbone totale", 0}};
            for (int i = 0; i < valeurs.length; i++) {
                var l = accueil.createRow(i);
                l.createCell(1).setCellValue((String) valeurs[i][0]);
                if (valeurs[i][1] instanceof Integer n) l.createCell(2).setCellValue(n);
                else l.createCell(2).setCellValue((String) valeurs[i][1]);
            }
            wb.createSheet("FACTEURS EMISSION").createRow(0).createCell(0).setCellValue("Données de test");
            for (var onglet : AlignementModele.gabarit().entrySet()) {
                var feuille = wb.createSheet(onglet.getKey());
                boolean energie = onglet.getKey().equals("ENERGIE");
                var cellules = new LinkedHashMap<>(onglet.getValue());
                if (energie) { cellules.put("A12", LIBELLE); cellules.put("D12", new BigDecimal("1200")); }
                for (var c : cellules.entrySet()) {
                    var ref = new CellReference(c.getKey());
                    int ligne = ref.getRow() + (energie && ref.getRow() >= 2 ? 2 : 0);
                    var row = feuille.getRow(ligne) == null ? feuille.createRow(ligne) : feuille.getRow(ligne);
                    if (c.getValue() instanceof BigDecimal n) row.createCell(ref.getCol()).setCellValue(n.doubleValue());
                    else row.createCell(ref.getCol()).setCellValue(String.valueOf(c.getValue()));
                }
            }
            wb.write(sortie);
            return sortie.toByteArray();
        }
    }

    private JsonNode lire(String contenu) throws Exception { return json.readTree(contenu); }

    @Test
    @Transactional
    void verifierPuisMemoriserUneCorrespondance() throws Exception {
        var entite = entites.saveAndFlush(nouvelleEntite(2093));
        long id = entite.getId();
        String token = "Bearer " + jwt.generateToken(nouveauCompte(entite, true, false).getEmail());
        String url = "/api/historiques/" + id;
        var fichier = new MockMultipartFile("file", "classeur.xlsx", "application/octet-stream", classeur());
        String correspondance = json.writeValueAsString(List.of(new AlignementModele.Libelle("ENERGIE", "A12", LIBELLE)));

        // Onglet décalé, libellé inconnu : signalé, rien de deviné.
        var a = lire(mvc.perform(multipart(url + "/apercu").file(fichier).header(AUTHORIZATION, token))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertEquals(0, a.path("bilan").path("erreurs").size(), a.path("bilan").path("erreurs").toString());
        assertTrue(a.path("bilan").path("correspondancesAVerifier").asBoolean());
        var energie = new ArrayList<JsonNode>();
        a.path("bilan").path("correspondances").forEach(o -> { if (o.path("onglet").asText().equals("ENERGIE")) energie.add(o); });
        assertEquals("REALIGNE", energie.get(0).path("statut").asText());
        assertTrue(energie.get(0).path("ecarts").toString().contains(LIBELLE));

        // Confirmation refusée tant que la lecture n'est pas vérifiée.
        mvc.perform(multipart(url + "/confirmer").file(fichier).param("empreinte", a.path("empreinte").asText())
            .header(AUTHORIZATION, token)).andExpect(status().isUnprocessableEntity());

        // Correspondance proposée : nouvel aperçu, nouvelle empreinte.
        var b = lire(mvc.perform(multipart(url + "/apercu").file(fichier).param("correspondances", correspondance)
            .header(AUTHORIZATION, token)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertNotEquals(a.path("empreinte").asText(), b.path("empreinte").asText());
        assertFalse(b.path("bilan").path("correspondances").toString().contains("NON_REPRIS"));
        mvc.perform(multipart(url + "/confirmer").file(fichier).param("empreinte", b.path("empreinte").asText())
            .param("correspondances", correspondance).param("correspondancesVerifiees", "true")
            .header(AUTHORIZATION, token)).andExpect(status().isCreated());

        // Mémorisée pour l'établissement, invisible des autres.
        var liste = lire(mvc.perform(get(url + "/correspondances").header(AUTHORIZATION, token))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertEquals(1, liste.size());
        assertEquals(LIBELLE, liste.get(0).path("libelle").asText());
        var autre = entites.saveAndFlush(nouvelleEntite(2093));
        String tokenAutre = "Bearer " + jwt.generateToken(nouveauCompte(autre, true, false).getEmail());
        mvc.perform(get(url + "/correspondances").header(AUTHORIZATION, tokenAutre)).andExpect(status().isForbidden());
        mvc.perform(multipart(url + "/apercu").file(fichier).param("correspondances", "[{\"onglet\":\"INCONNU\",\"adresse\":\"A1\",\"libelle\":\"x\"}]")
            .header(AUTHORIZATION, token)).andExpect(status().isBadRequest());

        mvc.perform(delete(url + "/correspondances").param("onglet", "ENERGIE").param("adresse", "A12").param("libelle", LIBELLE)
            .header(AUTHORIZATION, token)).andExpect(status().isNoContent());
        assertEquals(0, jdbc.queryForObject("select count(*) from correspondance_import where entite_id=?", Integer.class, id));
    }
}
