package tcucl.back_tcucl.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.transaction.annotation.Transactional;
import tcucl.back_tcucl.config.AnneeConfig;
import tcucl.back_tcucl.dto.CreationEntiteEtAdminDto_SuperAdmin;
import tcucl.back_tcucl.dto.onglet.emissionFugitive.MachineEmissionFugitiveDto;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.Entite;
import tcucl.back_tcucl.entity.Utilisateur;
import tcucl.back_tcucl.entity.onglet.emissionFugitive.MachineEmissionFugitive;
import tcucl.back_tcucl.entity.onglet.emissionFugitive.enums.EnumEmissionFugitive_TypeFluide;
import tcucl.back_tcucl.exceptionPersonnalisee.EmailDejaPrisException;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named = "TCUCL_TEST_JDBC_URL", matches = "jdbc:postgresql:.+")
class AnneesEtComptesPostgresTest extends SupportParcoursPostgres {

    @Test
    @Transactional
    void i08_laCreationRattacheLeCompteAdminEtInitialiseSesAnnees() {
        String nom = "Nouveau campus " + UUID.randomUUID();
        String adresse = UUID.randomUUID() + "@example.invalid";

        parametres.creerEntiteEtAdmin(new CreationEntiteEtAdminDto_SuperAdmin(
                nom, "Formation", "Admin", "Test", adresse, false));
        relireDepuisPostgres();

        var entite = entites.findByNom(nom).orElseThrow();
        var administrateur = utilisateurs.findByEmail(adresse).orElseThrow();
        assertThat(administrateur.getEntite().getId()).isEqualTo(entite.getId());
        assertThat(administrateur.getEstAdmin()).isTrue();
        assertThat(entite.getAnnees()).extracting(Annee::getAnneeValeur)
                .contains(2019, AnneeConfig.getAnneeCourante());
        assertThat(entite.getAnnees()).allSatisfy(annee ->
                assertThat(annee.getOnglets()).allSatisfy(onglet -> assertThat(onglet.getId()).isNotNull()));
    }

    @Test
    void i08_unEmailDejaInscritAnnuleLaCreationDeLEntite() {
        String nom = "Entite sans admin " + UUID.randomUUID();
        String adresseExistante = utilisateurs.findAll().get(0).getEmail();

        assertThatThrownBy(() -> parametres.creerEntiteEtAdmin(new CreationEntiteEtAdminDto_SuperAdmin(
                nom, "Formation", "Admin", "Test", adresseExistante, false)))
                .isInstanceOf(EmailDejaPrisException.class);

        assertThat(entites.findByNom(nom)).isEmpty();
    }

    @Test
    @Transactional
    void i13_laPropagationNeToucheNiLePasseNiLesAutresEntites() {
        var entite = nouvelleEntite(2085);
        entite.addAnnee(new Annee(2086));
        entite.addAnnee(new Annee(2087));
        entites.saveAndFlush(entite);
        var autre = entites.saveAndFlush(nouvelleEntite(2087));
        long source = entite.getAnnees().get(1).getEmissionFugitiveOnglet().getId();
        var machine = new MachineEmissionFugitiveDto();
        machine.setDescriptionMachine("Climatiseur");
        machine.setTauxDeFuiteConnu(true);
        machine.setTauxDeFuite(5f);
        machine.setQuantiteFluideKg(20f);
        machine.setTypeFluide(EnumEmissionFugitive_TypeFluide.R134a);

        fugitives.ajouterMachine(source, machine);
        relireDepuisPostgres();

        assertThat(annee(entite.getId(), 2085).getEmissionFugitiveOnglet().getMachinesEmissionFugitive()).isEmpty();
        var machineSource = annee(entite.getId(), 2086).getEmissionFugitiveOnglet().getMachinesEmissionFugitive();
        var machineFuture = annee(entite.getId(), 2087).getEmissionFugitiveOnglet().getMachinesEmissionFugitive();
        assertThat(machineSource).extracting(MachineEmissionFugitive::getDescriptionMachine).containsExactly("Climatiseur");
        assertThat(machineFuture).extracting(MachineEmissionFugitive::getDescriptionMachine).containsExactly("Climatiseur");
        assertThat(machineFuture.get(0).getId()).isNotEqualTo(machineSource.get(0).getId());
        assertThat(annee(autre.getId(), 2087).getEmissionFugitiveOnglet().getMachinesEmissionFugitive()).isEmpty();
    }

    @Test
    @Transactional
    void i28_unMotDePasseReinitialisePermetDeSeReconnecterEtLeJetonEstConsomme() throws Exception {
        var entite = entites.saveAndFlush(nouvelleEntite(2094));
        String adresse = UUID.randomUUID() + "@example.invalid";
        String ancien = "AncienSecret42!";
        String nouveau = "NouveauSecret42!";
        var compte = new Utilisateur("Test", "Reset", encodeur.encode(ancien), adresse, false, "USER", false, false, entite);
        compte.setPasswordChangedAt(Instant.now().minusSeconds(60));
        utilisateurs.saveAndFlush(compte);
        relireDepuisPostgres();

        mvc.perform(post("/api/auth/forgot-password").contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of("email", adresse))))
                .andExpect(status().isOk());
        var lien = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(email).sendPasswordResetEmail(org.mockito.ArgumentMatchers.eq("Reset"),
                org.mockito.ArgumentMatchers.eq("Test"), org.mockito.ArgumentMatchers.eq(adresse), lien.capture());
        String jeton = lien.getValue().split("[?&]token=", 2)[1];
        String confirmation = json.writeValueAsString(java.util.Map.of("token", jeton, "newPassword", nouveau));

        mvc.perform(post("/api/auth/reset-password").contentType(APPLICATION_JSON).content(confirmation))
                .andExpect(status().isOk());
        relireDepuisPostgres();
        mvc.perform(post("/api/auth/reset-password").contentType(APPLICATION_JSON).content(confirmation))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/connexion").contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of("email", adresse, "mdp", nouveau))))
                .andExpect(status().isOk());
    }

    @Test
    @Transactional
    void i10_laRelanceNAjouteQuUneFoisLAnneePourLEntiteQuiLAttend() {
        int courante = AnneeConfig.getAnneeCourante();
        var aJour = entites.saveAndFlush(nouvelleEntite(courante));
        var enAttente = entites.saveAndFlush(nouvelleEntite(courante - 1));
        relireDepuisPostgres();

        parametres.creerAnneeSuivante();
        relireDepuisPostgres();
        assertThat(entites.findById(enAttente.getId()).orElseThrow().getAnnees())
                .extracting(Annee::getAnneeValeur).containsExactlyInAnyOrder(courante - 1, courante);
        assertThat(entites.findById(aJour.getId()).orElseThrow().getAnnees())
                .extracting(Annee::getAnneeValeur).containsExactly(courante);
        assertThat(parametres.peutCreerUneNouvelleAnnee()).isFalse();
        assertThatThrownBy(parametres::creerAnneeSuivante)
                .isInstanceOf(tcucl.back_tcucl.exceptionPersonnalisee.AnneeUniversitaireDejaCreeException.class);
    }

    @Test
    @Transactional
    void i12_leRattrapageConserveLesAnciennesSaisiesApresRechargement() {
        var entite = nouvelleEntite(2019);
        entite.addAnnee(new Annee(2021));
        var bilan = entite.getAnnees().get(1);
        bilan.getGeneralOnglet().setNbEtudiant(32);
        var technique = new Entite("Technique " + UUID.randomUUID(), "SUPERADMIN");
        technique.addAnnee(new Annee(2000));
        entites.saveAndFlush(entite);
        entites.saveAndFlush(technique);

        parametres.completerAnneesManquantes();
        relireDepuisPostgres();

        assertThat(annee(entite.getId(), 2020).getOnglets()).hasSize(13);
        assertThat(annee(entite.getId(), 2021).getGeneralOnglet().getNbEtudiant()).isEqualTo(32);
        assertThat(entites.findById(technique.getId()).orElseThrow().getAnnees())
                .extracting(Annee::getAnneeValeur).containsExactly(2000);
    }

    @Test
    @Transactional
    void i27_unEmailDejaInscritEstRefuseQuelleQueSoitSaCasse() throws Exception {
        var entite = entites.saveAndFlush(nouvelleEntite(2094));
        String admin = creerCompte(entite, true);
        String adresse = UUID.randomUUID() + "@example.invalid";
        String url = "/api/parametre/inscription-utilisateur/" + entite.getId();
        var compte = java.util.Map.of("nom", "Test", "prenom", "Compte", "estAdmin", false);
        var premier = new java.util.HashMap<String, Object>(compte);
        premier.put("email", adresse);
        var doublon = new java.util.HashMap<String, Object>(compte);
        doublon.put("email", adresse.toUpperCase(java.util.Locale.ROOT));

        mvc.perform(post(url).header(AUTHORIZATION, admin).contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(premier))).andExpect(status().isOk());
        relireDepuisPostgres();

        assertAll("Unicité de l'adresse indépendamment de la casse",
                () -> mvc.perform(post(url).header(AUTHORIZATION, admin).contentType(APPLICATION_JSON)
                                .content(json.writeValueAsString(doublon))).andExpect(status().isConflict()),
                () -> {
                    relireDepuisPostgres();
                    assertThat(jdbc.queryForObject("select count(*) from utilisateur where lower(email) = ?",
                            Long.class, adresse)).isEqualTo(1L);
                });
    }

    @Test
    @Transactional
    void i27_laConnexionAccepteUneVarianteDeCasseDeLAdresse() throws Exception {
        var entite = entites.saveAndFlush(nouvelleEntite(2094));
        String adresse = UUID.randomUUID() + "@example.invalid";
        String motDePasse = "ExempleValide42!";
        utilisateurs.saveAndFlush(new Utilisateur("Test", "Compte", encodeur.encode(motDePasse), adresse,
                false, "USER", false, false, entite));
        relireDepuisPostgres();

        mvc.perform(post("/api/auth/connexion").contentType(APPLICATION_JSON).content(json.writeValueAsString(
                        java.util.Map.of("email", adresse.toUpperCase(java.util.Locale.ROOT), "mdp", motDePasse))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.jeton").isNotEmpty());
    }

    @Test
    void i29_leServeurInitialiseLesMigrationsEtProtegeLesRoutesDeControle() throws Exception {
        assertThat(jdbc.queryForObject("""
                select count(*) from flyway_schema_history where version in ('1', '2') and success
                """, Long.class)).isEqualTo(2L);
        mvc.perform(get("/api/test")).andExpect(status().isForbidden());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isForbidden());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    void i11_laBaseRefuseDeuxAnneesIdentiquesPourUneMemeEntite() {
        var entite = entites.saveAndFlush(nouvelleEntite(2094));
        Long id = entite.getId();

        assertThatThrownBy(() -> jdbc.update("""
                insert into annee (id, annee_valeur, entite_id)
                select nextval('annee_seq'), 2094, ?
                """, id))
                .isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
    }

    @Test
    @Transactional
    void i27_unAdminNePeutModifierQueLeStatutDesComptesDeSonEntite() throws Exception {
        var campus = entites.saveAndFlush(nouvelleEntite(2094));
        var autreCampus = entites.saveAndFlush(nouvelleEntite(2094));
        var admin = nouveauCompte(campus, true, false);
        var utilisateur = nouveauCompte(campus, false, false);
        var autreUtilisateur = nouveauCompte(autreCampus, false, false);
        String autorisation = "Bearer " + jwt.generateToken(admin.getEmail());
        relireDepuisPostgres();

        assertAll("Périmètre du rôle administrateur",
                () -> mvc.perform(patch("/api/parametre/modifier-est-admin/{id}", utilisateur.getId())
                                .param("estAdmin", "true").header(AUTHORIZATION, autorisation))
                        .andExpect(status().isOk()),
                () -> mvc.perform(patch("/api/parametre/modifier-est-admin/{id}", autreUtilisateur.getId())
                                .param("estAdmin", "true").header(AUTHORIZATION, autorisation))
                        .andExpect(status().isForbidden()),
                () -> {
                    relireDepuisPostgres();
                    assertThat(utilisateurs.findById(utilisateur.getId()).orElseThrow().getEstAdmin()).isTrue();
                    assertThat(utilisateurs.findById(autreUtilisateur.getId()).orElseThrow().getEstAdmin()).isFalse();
                });
    }
}
