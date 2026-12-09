package tcucl.back_tcucl.historique;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.mock.web.MockMultipartFile;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="TCUCL_TEST_JDBC_URL", matches=".+")
class ImportHistoriquePostgresTest {
    private static byte[] chargerClasseur() throws java.io.IOException {
        String chemin = System.getenv("TCUCL_TEST_BILAN_XLSX");
        if (chemin != null && !chemin.isBlank()) {
            Path fichier = Path.of(chemin);
            assertTrue(Files.isRegularFile(fichier), "Classeur de test introuvable : " + fichier);
            return Files.readAllBytes(fichier);
        }

        try (var flux = ImportHistoriquePostgresTest.class.getResourceAsStream("/bilans/junia-2025.xlsx")) {
            assertNotNull(flux, "Ressource de test manquante : /bilans/junia-2025.xlsx");
            return flux.readAllBytes();
        }
    }

    @Test
    void importerJunia2025EtRefuserLesDoublons() throws Exception {
        byte[] source = chargerClasseur();
        var fichier=new MockMultipartFile("file","historique.xlsx","application/octet-stream",source);
        try(var connexion=DriverManager.getConnection(System.getenv("TCUCL_TEST_JDBC_URL"),
                System.getenv("TCUCL_TEST_DB_USER"),System.getenv("TCUCL_TEST_DB_PASSWORD"))) {
            connexion.setAutoCommit(false);
            try {
                var db=new JdbcTemplate(new SingleConnectionDataSource(connexion,true));
                db.execute("create temp table entite(id bigint primary key, nom text)");
                db.execute("create temp table facteurs_emission(categorie text,type text,unite text,facteur_emission real,annee_validite integer)");
                db.execute("create temp table annee(id bigint, entite_id bigint, annee_valeur integer)");
                String ddl=new String(getClass().getResourceAsStream("/db/migration/V3__bilan_historique.sql").readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
                db.execute(ddl.replace("CREATE TABLE bilan_historique","CREATE TEMP TABLE bilan_historique"));
                db.update("insert into entite values(1,'JUNIA'),(2,'Autre établissement')");
                var json=new ObjectMapper();
                var api=new ImportHistoriqueController(db,json);
                var a=(ImportHistoriqueController.Apercu) api.apercu(1,fichier).getBody();
                assertNotNull(a);
                assertFalse(a.existe());
                assertEquals(2025,a.bilan().annee());
                assertEquals(399,a.bilan().salaries());
                assertEquals(4112,a.bilan().etudiants());
                assertEquals(3384.483678,a.bilan().total().doubleValue(),0.00001);
                assertTrue(a.bilan().erreurs().isEmpty(),a.bilan().erreurs().toString());
                assertEquals(13,a.bilan().postes().size());
                var dechets=a.bilan().postes().stream().filter(p->p.nom().equals("DECHETS")).findFirst().orElseThrow();
                assertTrue(dechets.cellules().stream().anyMatch(c->c.adresse().equals("B5") && c.valeur().toString().equals("4.239")));
                assertTrue(api.annees(1).isEmpty());
                assertEquals(409,api.confirmer(1,fichier,"autre",null).getStatusCode().value());
                assertEquals(201,api.confirmer(1,fichier,a.empreinte(),null).getStatusCode().value());
                assertEquals(409,api.confirmer(1,fichier,a.empreinte(),null).getStatusCode().value());
                assertArrayEquals(source,api.source(1,2025).getBody());
                var entites=org.mockito.Mockito.mock(tcucl.back_tcucl.service.EntiteService.class);
                var junia=new tcucl.back_tcucl.entity.Entite("JUNIA","EDUC_SUP");
                junia.setId(1L);
                org.mockito.Mockito.when(entites.getAllEntites()).thenReturn(java.util.List.of(junia));
                var saisie=new tcucl.back_tcucl.service.impl.SyntheseEGESServiceImpl(null,entites,null,null,null,null,null,null,null,null,null,null,null,null,null);
                var service=new SyntheseAvecHistorique(saisie,db,json);
                var consolide=service.getSyntheseConsolidee(2025);
                assertEquals(1,consolide.getNombreEntites());
                assertEquals(3384.484,consolide.getBilanCarboneTotalConsolide(),0.001);
                assertEquals(4511,consolide.getEffectifTotalConsolide());
                var synth=service.getSyntheseEGESResultat(1L,2025);
                assertEquals(4511,synth.getEffectifTotal());
                assertEquals(750.2735,synth.getBilanCarboneTotalParUsager(),0.001);
                assertEquals(404,api.consulter(2,2025).getStatusCode().value());
                db.execute("create temp table general_onglet(annee_id bigint, nb_salarie integer, nb_etudiant integer)");
                db.execute("create temp table energie_onglet(annee_id bigint, conso_elec_chauffage real, conso_elec_specifique real, conso_eau real)");
                db.execute("create temp table mobilite_domicile_travail_onglet(annee_id bigint, voiture_thermique_salarie_km integer, voiture_thermique_etudiant_km integer, voiture_electrique_salarie_km integer, voiture_electrique_etudiant_km integer, voiture_hybride_salarie_km integer, voiture_hybride_etudiant_km integer, moto_salarie_km integer, moto_etudiant_km integer, train_regional_salarie_km integer, train_regional_etudiant_km integer, bus_salarie_km integer, bus_etudiant_km integer, metro_tramway_salarie_km integer, metro_tramway_etudiant_km integer, velo_salarie_km integer, velo_etudiant_km integer, trottinette_electrique_salarie_km integer, trottinette_electrique_etudiant_km integer, velo_electrique_salarie_km integer, velo_electrique_etudiant_km integer, marcheapied_salarie_km integer, marcheapied_etudiant_km integer)");
                db.execute("create temp table achat_consommable(id bigint, papier_nb real,papier_t real,livres_nb real,livres_t real,carton_neuf_t real,carton_recycle_t real,petites_fournitures_eur real,nb_feuilles_imprimees_jet_encre_nb real,nb_feuilles_imprimees_toner_nb real,produits_pharmaceutiques_eur real)");
                db.execute("create temp table achat_onglet(annee_id bigint,achat_consommable_id bigint)");
                db.update("insert into mobilite_domicile_travail_onglet(annee_id) values(12)");
                db.update("insert into achat_consommable(id) values(1)");
                db.update("insert into achat_onglet values(12,1)");
                db.update("insert into annee values(12,2,2025)");
                db.update("insert into general_onglet values(12,77,null)");
                db.update("insert into energie_onglet values(12,null,0,45)");
                assertEquals(409,api.confirmer(2,fichier,a.empreinte(),null).getStatusCode().value());
                var autre=(ImportHistoriqueController.Apercu) api.apercu(2,fichier).getBody();
                assertEquals(3,autre.champs().stream().filter(ChampsHistoriques.Champ::isConflit).count());
                db.update("update energie_onglet set conso_eau=46");
                assertEquals(409,api.confirmer(2,fichier,autre.empreinte(),java.util.Set.of("EAU")).getStatusCode().value());
                autre=(ImportHistoriqueController.Apercu) api.apercu(2,fichier).getBody();
                assertEquals(201,api.confirmer(2,fichier,autre.empreinte(),java.util.Set.of("EAU")).getStatusCode().value());
                assertEquals(3854,db.queryForObject("select conso_eau from energie_onglet",Integer.class));
                assertEquals(753000,db.queryForObject("select nb_feuilles_imprimees_toner_nb from achat_consommable",Integer.class));
                assertEquals(756583,db.queryForObject("select voiture_thermique_salarie_km from mobilite_domicile_travail_onglet",Integer.class));
                assertEquals(77,db.queryForObject("select nb_salarie from general_onglet",Integer.class));
                assertEquals(4112,db.queryForObject("select nb_etudiant from general_onglet",Integer.class));
            } finally { connexion.rollback(); }
        }
    }
}
