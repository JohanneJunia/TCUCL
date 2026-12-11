package tcucl.back_tcucl.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.annotation.Transactional;
import tcucl.back_tcucl.config.AnneeConfig;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmissionParametre;
import tcucl.back_tcucl.entity.onglet.batiment.BatimentExistantOuNeufConstruit;
import tcucl.back_tcucl.entity.onglet.batiment.EntretienCourant;
import tcucl.back_tcucl.entity.onglet.emissionFugitive.MachineEmissionFugitive;
import tcucl.back_tcucl.entity.onglet.emissionFugitive.enums.EnumEmissionFugitive_TypeFluide;
import tcucl.back_tcucl.entity.onglet.energie.enums.EnumEnergie_UniteGaz;
import tcucl.back_tcucl.entity.onglet.mobInternationale.MobInternationalOnglet;
import tcucl.back_tcucl.entity.onglet.mobInternationale.enums.EnumMobInternationale_Pays;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named = "TCUCL_TEST_JDBC_URL", matches = "jdbc:postgresql:.+")
class ParcoursPostgresTest extends SupportParcoursPostgres {

    @Test
    void i01_unReimportInvalideRestaureLeJeuDejaValide() throws IOException {
        int annee = anneeLibrePourImport();
        String categorie = "Test rollback " + UUID.randomUUID();

        facteurs.importFacteurEmissionFromExcel(classeur("facteurs.xlsx", feuille -> {
            ligneFacteur(feuille.createRow(3), categorie, "Gaz").setCellValue(40);
            ligneFacteur(feuille.createRow(4), categorie, "Bois").setCellValue(12);
        }), annee);

        try {
            var fichierInvalide = classeur("facteurs.xlsx", feuille -> {
                ligneFacteur(feuille.createRow(3), categorie, "Gaz").setCellValue(99);
                ligneFacteur(feuille.createRow(4), categorie, "Bois").setCellValue("invalide");
            });

            assertThatIllegalArgumentException()
                    .isThrownBy(() -> facteurs.importFacteurEmissionFromExcel(fichierInvalide, annee))
                    .withMessageContaining("ligne 5");

            assertThat(jdbc.queryForList("""
                    select facteur_emission from facteurs_emission
                    where annee_validite = ? and categorie = ? order by type
                    """, Float.class, annee, categorie)).containsExactly(12f, 40f);
        } finally {
            jdbc.update("delete from facteurs_emission where annee_validite = ? and categorie = ?", annee, categorie);
        }
    }

    @ParameterizedTest(name = "Conserver les voyages existants = {0}")
    @ValueSource(booleans = {true, false})
    @Transactional
    void i05_i06_lesModesDImportEnregistrentLeBonEnsembleDeVoyages(boolean ajouter) throws Exception {
        var entite = nouvelleEntite(2093);
        var onglet = entite.getAnnees().get(0).getMobInternationalOnglet();
        onglet.getVoyages().add(voyage(EnumMobInternationale_Pays.ALLEMAGNE, 7, 3));
        onglet.getVoyages().add(voyage(EnumMobInternationale_Pays.CANADA, 13, 0));
        entites.saveAndFlush(entite);
        String autorisation = creerCompte(entite, false);
        long ongletId = onglet.getId();
        relireDepuisPostgres();

        var fichier = classeur("voyages.xlsx", feuille -> {
            ligneVoyage(feuille.createRow(3), "Allemagne", 2, 5);
            ligneVoyage(feuille.createRow(4), "Japon", 11, 0);
        });

        mvc.perform(multipart("/api/mobInternationaleOnglet/{id}/import-voyage", ongletId)
                        .file(fichier).param("rajouter", String.valueOf(ajouter))
                        .header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk());
        relireDepuisPostgres();

        List<String> attendus = ajouter
                ? List.of("ALLEMAGNE/9/8", "CANADA/13/0", "JAPON/11/0")
                : List.of("ALLEMAGNE/2/5", "JAPON/11/0");
        assertThat(voyagesPersistes(ongletId)).containsExactlyInAnyOrderElementsOf(attendus);
    }

    @Test
    void i07_unRemplacementMalFormeConserveLesVoyagesApresAnnulation() throws IOException {
        var onglet = new MobInternationalOnglet();
        onglet.getVoyages().add(voyage(EnumMobInternationale_Pays.ALLEMAGNE, 7, 3));
        onglet.getVoyages().add(voyage(EnumMobInternationale_Pays.CANADA, 13, 0));
        long ongletId = ongletsMobilite.saveAndFlush(onglet).getId();

        try {
            var fichier = classeur("voyages.xlsx", feuille -> {
                feuille.createRow(3).createCell(0).setCellValue("Allemagne");
                feuille.getRow(3).createCell(7).setCellValue(2);
                feuille.createRow(4).createCell(0).setCellValue("Canada");
                feuille.getRow(4).createCell(7).setCellValue("invalide");
            });

            assertThatIllegalArgumentException()
                    .isThrownBy(() -> mobilite.importVoyagesFromExcel(ongletId, fichier, false))
                    .withMessageContaining("Nombre invalide");

            var voyagesPersistes = transactions.execute(status -> voyagesPersistes(ongletId));
            assertThat(voyagesPersistes).containsExactlyInAnyOrder("ALLEMAGNE/7/3", "CANADA/13/0");
        } finally {
            ongletsMobilite.deleteById(ongletId);
        }
    }

    @Test
    @Transactional
    void i09_laNouvelleAnneeReprendLePatrimoineEtCopieLesMachines() {
        int anneeCourante = AnneeConfig.getAnneeCourante();
        var entite = nouvelleEntite(anneeCourante - 1);
        var ancienne = entite.getAnnees().get(0);
        var batiment = new BatimentExistantOuNeufConstruit();
        batiment.setNom_ou_adresse("Atelier");
        batiment.setAcvBatimentRealisee(false);
        ancienne.getBatimentImmobilisationMobilierOnglet().ajouterBatimentExistantOuNeufConstruit(batiment);
        var entretien = new EntretienCourant();
        entretien.setNom_adresse("Entretien atelier");
        ancienne.getBatimentImmobilisationMobilierOnglet().ajouterEntretienCourant(entretien);
        var machine = new MachineEmissionFugitive();
        machine.setDescriptionMachine("Pompe");
        machine.setTypeFluide(EnumEmissionFugitive_TypeFluide.R134a);
        machine.setQuantiteFluideKg(20f);
        machine.setTauxDeFuiteConnu(true);
        machine.setTauxDeFuite(5f);
        ancienne.getEmissionFugitiveOnglet().getMachinesEmissionFugitive().add(machine);
        long entiteId = entites.saveAndFlush(entite).getId();

        parametres.creerAnneeSuivante();
        relireDepuisPostgres();

        var anneePrecedente = annee(entiteId, anneeCourante - 1);
        var nouvelle = annee(entiteId, anneeCourante);
        assertThat(nouvelle.getBatimentImmobilisationMobilierOnglet().getBatimentExistantOuNeufConstruits())
                .extracting(BatimentExistantOuNeufConstruit::getNom_ou_adresse).containsExactly("Atelier");
        assertThat(nouvelle.getBatimentImmobilisationMobilierOnglet().getEntretienCourants())
                .extracting(EntretienCourant::getNom_adresse).containsExactly("Entretien atelier");
        var machines = nouvelle.getEmissionFugitiveOnglet().getMachinesEmissionFugitive();
        assertThat(machines).extracting(MachineEmissionFugitive::getDescriptionMachine).containsExactly("Pompe");
        assertThat(machines.get(0).getId())
                .isNotEqualTo(anneePrecedente.getEmissionFugitiveOnglet().getMachinesEmissionFugitive().get(0).getId());
        machines.get(0).setDescriptionMachine("Pompe modifiée");
        relireDepuisPostgres();

        assertThat(annee(entiteId, anneeCourante - 1).getEmissionFugitiveOnglet().getMachinesEmissionFugitive())
                .extracting(MachineEmissionFugitive::getDescriptionMachine).containsExactly("Pompe");
        assertThat(annee(entiteId, anneeCourante).getEmissionFugitiveOnglet().getMachinesEmissionFugitive())
                .extracting(MachineEmissionFugitive::getDescriptionMachine).containsExactly("Pompe modifiée");
    }

    @Test
    @Transactional
    void i21_laSyntheseAgregeLesSaisiesEtFacteursPersistes() throws Exception {
        int annee = 2091;
        var entite = nouvelleEntite(annee);
        var bilan = entite.getAnnees().get(0);
        bilan.getGeneralOnglet().setNbEtudiant(80);
        bilan.getGeneralOnglet().setNbSalarie(20);
        bilan.getEnergieOnglet().setConsoGaz(120f);
        bilan.getEnergieOnglet().setUniteGaz(EnumEnergie_UniteGaz.MWH_PCS);
        bilan.getDechetOnglet().getQuantites().put("BIO_COMPOST", 10d);
        entites.saveAndFlush(entite);

        insererFacteur(annee, FacteurEmissionParametre.ENERGIE, FacteurEmissionParametre.ENERGIE_.GAZ,
                EnumEnergie_UniteGaz.MWH_PCS.getLibelle(), 100f);
        insererFacteur(annee, "Biodéchets", "Compostage", "produit", 300f);
        insererFacteur(annee, "Biodéchets", "Compostage", "evite", 200f);
        String autorisation = creerCompte(entite, false);
        relireDepuisPostgres();

        mvc.perform(get("/api/synthese-eges/{entiteId}", entite.getId())
                        .param("annee", String.valueOf(annee))
                        .header(AUTHORIZATION, autorisation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.effectifTotal").value(100))
                .andExpect(jsonPath("$.energieGlobal").value(12.0))
                .andExpect(jsonPath("$.dechetGlobal").value(3.0))
                .andExpect(jsonPath("$.bilanCarboneTotalGlobal").value(15.0))
                .andExpect(jsonPath("$.calculComplet").value(false))
                .andExpect(jsonPath("$.avertissementsCalcul").isNotEmpty())
                .andExpect(jsonPath("$.bilanCarboneTotalParUsager").value(150.0))
                .andExpect(jsonPath("$.emissionEvitee").value(2.0));
    }

    @Test
    @Transactional
    void i26_lesDroitsSontAppliquesAuxEntitesAuxOngletsEtAuxActionsAdmin() throws Exception {
        int annee = 2092;
        var propre = entites.saveAndFlush(nouvelleEntite(annee));
        var autre = entites.saveAndFlush(nouvelleEntite(annee));
        String utilisateur = creerCompte(propre, false);
        String superadmin = creerCompte(propre, true);
        long ongletPropre = propre.getAnnees().get(0).getEnergieOnglet().getId();
        var energieAutre = autre.getAnnees().get(0).getEnergieOnglet();
        long ongletAutre = energieAutre.getId();
        Float consommationAutre = energieAutre.getConsoGaz();
        relireDepuisPostgres();

        mvc.perform(get("/api/general/{id}", propre.getId()).param("annee", String.valueOf(annee))
                        .header(AUTHORIZATION, utilisateur))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/energieOnglet/{id}", ongletPropre).header(AUTHORIZATION, utilisateur)
                        .contentType(APPLICATION_JSON).content("{\"estTermine\":false,\"consoGaz\":17}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/parametre/all-entite-nom-id").header(AUTHORIZATION, superadmin))
                .andExpect(status().isOk());

        assertAll("Refus d'accès et effets en base",
                () -> mvc.perform(get("/api/general/{id}", autre.getId()).param("annee", String.valueOf(annee))
                                .header(AUTHORIZATION, utilisateur))
                        .andExpect(status().isForbidden()),
                () -> mvc.perform(patch("/api/energieOnglet/{id}", ongletAutre).header(AUTHORIZATION, utilisateur)
                                .contentType(APPLICATION_JSON).content("{\"estTermine\":false,\"consoGaz\":42}"))
                        .andExpect(status().isForbidden()),
                () -> mvc.perform(get("/api/parametre/all-entite-nom-id").header(AUTHORIZATION, utilisateur))
                        .andExpect(status().isForbidden()),
                () -> {
                    relireDepuisPostgres();
                    assertThat(annee(propre.getId(), annee).getEnergieOnglet().getConsoGaz()).isEqualTo(17f);
                    assertThat(annee(autre.getId(), annee).getEnergieOnglet().getConsoGaz()).isEqualTo(consommationAutre);
                });
    }

}
