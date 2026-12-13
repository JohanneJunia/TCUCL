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
            org.junit.jupiter.api.Assumptions.assumeTrue(flux != null, "Classeur JUNIA 2025 absent (src/test/resources/bilans/junia-2025.xlsx ou TCUCL_TEST_BILAN_XLSX) : test ignoré.");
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
                try (var flux = getClass().getResourceAsStream("/db/migration/V7__journal_import_historique.sql")) {
                    assertNotNull(flux);
                    db.execute(new String(flux.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                }
                db.execute("alter table bilan_historique add column source_synthese varchar(12) not null default 'ARCHIVE', add column journal_lignes jsonb");
                try (var flux = getClass().getResourceAsStream("/db/migration/V9__reconciliation_scopes_historiques.sql")) {
                    assertNotNull(flux);
                    db.execute(new String(flux.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
                }
                try (var flux = getClass().getResourceAsStream("/db/migration/V10__facteurs_recalcul_historique.sql")) {
                    assertNotNull(flux); db.execute(new String(flux.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
                }
                try (var flux = getClass().getResourceAsStream("/db/migration/V11__reconciliation_bilan.sql")) {
                    assertNotNull(flux); db.execute(new String(flux.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
                }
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
                verifierDetails(synth);
                assertEquals(2669.483677,consolide.getTotalParPoste().getBilanCarboneTotalScope(),0.001);
                // Anciennes archives : pas de détails JSON. Le classeur conservé doit suffire.
                db.update("update bilan_historique set historique=historique - 'details' where entite_id=1 and annee=2025");
                verifierDetails(service.getSyntheseEGESResultat(1L,2025));
                assertArrayEquals(source,api.source(1,2025).getBody());
                // Validation par un administrateur sur une archive ancienne, puis annulation auditable.
                var avant = api.consulter(1,2025).getBody();
                var apercuScopes = (ImportHistoriqueController.ApercuReconciliation)api.apercuReconciliation(1,2025).getBody();
                assertTrue(apercuScopes.proposition().isEligible());
                assertEquals(715d,apercuScopes.proposition().ecart().doubleValue(),0.01);
                assertNull(apercuScopes.active());
                var auteur = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken("admin@test.invalid","",java.util.List.of());
                var poste = ReconciliationScopes.Poste.DEPLACEMENTS_PROFESSIONNELS;
                var demande = new ImportHistoriqueController.DemandeReconciliation(apercuScopes.revision(),poste,"Vérification du classeur",true,false);
                assertEquals(403,api.confirmerReconciliation(1,2025,demande,null).getStatusCode().value());
                assertEquals(400,api.confirmerReconciliation(1,2025,new ImportHistoriqueController.DemandeReconciliation(apercuScopes.revision(),poste,"Motif",false,false),auteur).getStatusCode().value());
                var validation = api.confirmerReconciliation(1,2025,demande,auteur);
                assertEquals(200,validation.getStatusCode().value());
                var valide = (ImportHistoriqueController.ApercuReconciliation)validation.getBody();
                assertEquals("admin@test.invalid",valide.active().auteur());
                assertEquals(1,valide.journal().size());
                var corrige = service.getSyntheseEGESResultat(1L,2025);
                assertEquals(1212.179022,corrige.getDeplacementProfessionnel(),0.001);
                assertEquals(3384.483677,corrige.getBilanCarboneTotalScope(),0.001);
                assertEquals(3384.483677,corrige.getBilanCarboneTotalGlobal(),0.001);
                assertNull(corrige.getEmissionDirecteHorsEnergie()); // Le reste n'est pas certifié.
                assertFalse(corrige.getAvertissementsCalcul().stream().anyMatch(m -> m.contains("écart secteur/scopes")));
                assertFalse(corrige.isCalculComplet());
                assertNotNull(corrige.getNoteReconciliationScopes());
                assertEquals(3384.483677,service.getSyntheseConsolidee(2025).getTotalParPoste().getBilanCarboneTotalScope(),0.001);
                assertEquals(409,api.confirmerReconciliation(1,2025,demande,auteur).getStatusCode().value());
                assertEquals(409,api.confirmerReconciliation(1,2025,new ImportHistoriqueController.DemandeReconciliation(valide.revision(),poste,"Doublon",true,false),auteur).getStatusCode().value());
                assertEquals(404,api.apercuReconciliation(2,2025).getStatusCode().value());
                var annulation = api.confirmerReconciliation(1,2025,new ImportHistoriqueController.DemandeReconciliation(valide.revision(),null,"Retour source",false,true),auteur);
                assertEquals(200,annulation.getStatusCode().value());
                var annule = (ImportHistoriqueController.ApercuReconciliation)annulation.getBody();
                assertNull(annule.active());
                assertEquals(2,annule.journal().size());
                verifierDetails(service.getSyntheseEGESResultat(1L,2025));
                assertEquals(avant,api.consulter(1,2025).getBody());
                assertArrayEquals(source,api.source(1,2025).getBody());
                assertEquals(404,api.consulter(2,2025).getStatusCode().value());
                db.execute("create temp table general_onglet(id bigint generated by default as identity primary key, annee_id bigint, nb_salarie integer, nb_etudiant integer)");
                db.execute("create temp table energie_onglet(id bigint generated by default as identity primary key, annee_id bigint, conso_elec_chauffage real, conso_elec_specifique real, conso_eau real)");
                db.execute("create temp table mobilite_domicile_travail_onglet(id bigint generated by default as identity primary key, annee_id bigint, voiture_thermique_salarie_km integer, voiture_thermique_etudiant_km integer, voiture_electrique_salarie_km integer, voiture_electrique_etudiant_km integer, voiture_hybride_salarie_km integer, voiture_hybride_etudiant_km integer, moto_salarie_km integer, moto_etudiant_km integer, train_regional_salarie_km integer, train_regional_etudiant_km integer, bus_salarie_km integer, bus_etudiant_km integer, metro_tramway_salarie_km integer, metro_tramway_etudiant_km integer, velo_salarie_km integer, velo_etudiant_km integer, trottinette_electrique_salarie_km integer, trottinette_electrique_etudiant_km integer, velo_electrique_salarie_km integer, velo_electrique_etudiant_km integer, marcheapied_salarie_km integer, marcheapied_etudiant_km integer)");
                db.execute("create temp table achat_consommable(id bigint, papier_nb real,papier_t real,livres_nb real,livres_t real,carton_neuf_t real,carton_recycle_t real,petites_fournitures_eur real,nb_feuilles_imprimees_jet_encre_nb real,nb_feuilles_imprimees_toner_nb real,produits_pharmaceutiques_eur real)");
                db.execute("create temp table achat_onglet(annee_id bigint,achat_consommable_id bigint)");
                db.execute("alter table energie_onglet add column conso_reseau_ville real, add column valeur_enum_energie_reseau_ville integer");
                db.execute("alter table mobilite_domicile_travail_onglet add column nb_jours_deplacement_salarie integer, add column nb_jours_deplacement_etudiant integer");
                db.execute("create temp table autre_mob_fr_onglet(id bigint primary key, annee_id bigint)");
                for (String personne : java.util.List.of("salarie","etudiant"))
                    for (String type : java.util.List.of("voiture_thermique","voiture_electrique","avion","france_train_regional","france_train_grandes_lignes","autocar"))
                        for (String champ : java.util.List.of("nb_aller_simple","distance_totale"))
                            db.execute("alter table autre_mob_fr_onglet add column "+personne+"_"+champ+"_"+type+" real");
                db.execute("insert into autre_mob_fr_onglet values(1,12)");
                db.execute("create temp table numerique_onglet(id bigint primary key,annee_id bigint,part_trafic_france_etranger real)");
                db.execute("insert into numerique_onglet values(1,12,null)");
                db.execute("create temp table vehicule_onglet(id bigint primary key,annee_id bigint)");
                db.execute("insert into vehicule_onglet values(1,12)");
                db.execute("create temp table vehicule(id bigint generated by default as identity primary key,modele_ou_immatriculation text,valeur_enum_type_vehicule integer,nombre_vehicules_identiques integer,nombre_kilometres_par_voiture_moyen real,vehicule_onglet_id bigint)");
                db.execute("create temp table equipement_numerique(id bigint generated by default as identity primary key,valeur_enum_equipement integer,nombre integer,duree_amortissement integer,emissions_ges_precises_connues boolean,emissions_reelles_par_produit_kgco2e real,equipement_numerique_id bigint)");

                db.execute("create temp table batiment_onglet(id bigint primary key,annee_id bigint)");
                db.execute("insert into batiment_onglet values(1,12)");
                db.execute("create temp table batiment_existant_ou_neuf_construit(id bigint generated by default as identity primary key,nom_ou_adresse text,date_construction date,date_derniere_grosse_renovation date,acv_batiment_realisee boolean,emissions_ges_reellestco2 real,valeur_enum_type_batiment integer,surface_enm2 real,valeur_enum_type_structure integer)");
                db.execute("create temp table batiment_onglet_associe_batiment(batiment_onglet_id bigint,batiment_id bigint)");
                db.execute("create temp table entretien_courant(id bigint generated by default as identity primary key,nom_adresse text,valeur_enum_type_travaux integer,date_travaux date,valeur_enum_type_batiment integer,surface_concernee real,duree_amortissement integer)");
                db.execute("create temp table batiment_onglet_associe_entretien(batiment_onglet_id bigint,entretien_id bigint)");
                db.execute("create temp table dechet(id bigint primary key,quantite_tonne real,valeur_enum_traitement integer)");
                db.execute("create temp table dechet_onglet(id bigint primary key,annee_id bigint,ordures_menageres_id bigint,cartons_id bigint,verre_id bigint,metaux_id bigint,textile_id bigint)");
                db.execute("insert into dechet values(1,null,null),(2,null,null),(3,null,null),(4,null,null),(5,null,null)");
                db.execute("insert into dechet_onglet values(1,12,1,2,3,4,5)");
                db.update("insert into mobilite_domicile_travail_onglet(annee_id) values(12)");
                db.update("insert into achat_consommable(id) values(1)");
                db.update("insert into achat_onglet values(12,1)");
                db.update("insert into annee values(12,2,2025)");
                db.update("insert into general_onglet(annee_id,nb_salarie,nb_etudiant) values(12,77,null)");
                db.update("insert into energie_onglet(annee_id,conso_elec_chauffage,conso_elec_specifique,conso_eau) values(12,null,0,45)");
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
                assertEquals(4,db.queryForObject("select count(*) from vehicule",Integer.class));
                assertEquals(8,db.queryForObject("select count(*) from equipement_numerique",Integer.class));
                // Les deux entretiens sans nom du classeur sont repris sous une identité dérivée de leur ligne.
                assertEquals(java.util.List.of("Entretien sans nom · Chauffage, ventilation, climatisation · 2024-09-01 (BATIMENTS!A25)",
                        "Entretien sans nom · Chauffage, ventilation, climatisation · 2024-09-01 (BATIMENTS!A26)"),
                    db.queryForList("select nom_adresse from entretien_courant order by id",String.class));
                assertEquals(4.239,db.queryForObject("select quantite_tonne from dechet where id=1",Double.class),0.00001);
                assertEquals(1,db.queryForObject("select valeur_enum_traitement from dechet where id=1",Integer.class));
                assertEquals(2802,db.queryForObject("select conso_reseau_ville from energie_onglet",Integer.class));
                assertEquals(195,db.queryForObject("select nb_jours_deplacement_salarie from mobilite_domicile_travail_onglet",Integer.class));
                assertEquals(1920000,db.queryForObject("select etudiant_distance_totale_avion from autre_mob_fr_onglet",Integer.class));
                assertEquals(77,db.queryForObject("select nb_salarie from general_onglet",Integer.class));
                assertEquals(4112,db.queryForObject("select nb_etudiant from general_onglet",Integer.class));

                // La suppression ne doit jamais toucher un autre établissement.
                var plan = api.apercuSuppression(2,2025).getBody();
                assertNotNull(plan);
                assertTrue(plan.journalDisponible());
                assertFalse(plan.champs().isEmpty());
                assertTrue(plan.champs().stream().noneMatch(JournalImportHistorique.EtatChamp::conflit));
                assertTrue(plan.champs().stream().anyMatch(c -> c.modification().cle().equals("EAU")
                        && c.modification().avant().intValueExact() == 46
                        && c.modification().apres().intValueExact() == 3854));
                assertTrue(plan.champs().stream().noneMatch(c -> c.modification().cle().equals("SALARIES")));
                assertEquals(409,api.supprimer(2,2025,"revision-perimee",true).getStatusCode().value());

                assertEquals(15,plan.lignes().size()); // 8 numériques, 4 véhicules, 1 bâtiment, 2 entretiens
                assertEquals(7272,db.queryForObject("select surface_enm2 from batiment_existant_ou_neuf_construit",Integer.class));
                db.update("insert into batiment_onglet_associe_batiment select 99,id from batiment_existant_ou_neuf_construit");
                assertEquals(409,api.supprimer(2,2025,plan.revision(),true).getStatusCode().value());
                db.update("delete from batiment_onglet_associe_batiment where batiment_onglet_id=99");
                db.update("update vehicule set nombre_vehicules_identiques=8 where modele_ou_immatriculation='Hyundai Kona Electrique'");
                assertEquals(409,api.supprimer(2,2025,plan.revision(),true).getStatusCode().value());
                db.update("update vehicule set nombre_vehicules_identiques=3 where modele_ou_immatriculation='Hyundai Kona Electrique'");
                // Une saisie manuelle postérieure bloque toute annulation, même après l'aperçu.
                db.update("update energie_onglet set conso_eau=9000");
                assertEquals(409,api.supprimer(2,2025,plan.revision(),true).getStatusCode().value());
                assertEquals(9000,db.queryForObject("select conso_eau from energie_onglet",Integer.class));
                assertEquals(4112,db.queryForObject("select nb_etudiant from general_onglet",Integer.class));
                assertEquals(200,api.consulter(2,2025).getStatusCode().value());
                assertTrue(api.apercuSuppression(2,2025).getBody().champs().stream()
                        .anyMatch(JournalImportHistorique.EtatChamp::conflit));

                // Même valeur mais ligne remplacée : la restauration doit être bloquée.
                db.update("update energie_onglet set conso_eau=3854");
                db.update("update energie_onglet set id=999");
                assertEquals(409,api.supprimer(2,2025,plan.revision(),true).getStatusCode().value());
                db.update("update energie_onglet set id=1");
                assertEquals(204,api.supprimer(2,2025,plan.revision(),true).getStatusCode().value());
                assertEquals(46,db.queryForObject("select conso_eau from energie_onglet",Integer.class));
                assertEquals(0,db.queryForObject("select count(*) from vehicule",Integer.class));
                assertEquals(0,db.queryForObject("select count(*) from batiment_existant_ou_neuf_construit",Integer.class));
                assertEquals(0,db.queryForObject("select count(*) from equipement_numerique",Integer.class));
                assertNull(db.queryForObject("select quantite_tonne from dechet where id=1",Double.class));
                assertNull(db.queryForObject("select nb_etudiant from general_onglet",Integer.class));
                assertNull(db.queryForObject("select nb_feuilles_imprimees_toner_nb from achat_consommable",Integer.class));
                assertNull(db.queryForObject("select voiture_thermique_salarie_km from mobilite_domicile_travail_onglet",Integer.class));
                assertEquals(77,db.queryForObject("select nb_salarie from general_onglet",Integer.class));
                assertEquals(404,api.consulter(2,2025).getStatusCode().value());
                assertEquals(404,api.source(2,2025).getStatusCode().value());
                assertEquals(200,api.consulter(1,2025).getStatusCode().value());
                assertEquals(1,db.queryForObject("select count(*) from annee where id=12",Integer.class));

                // Réimport possible, listes existantes conservées, traitement conflictuel non écrasé.
                db.update("insert into vehicule(modele_ou_immatriculation,vehicule_onglet_id) values('Saisie manuelle',1)");
                db.update("update dechet set valeur_enum_traitement=0 where id=1");
                // L'ancienne confirmation ne peut supprimer un nouvel import.
                autre=(ImportHistoriqueController.Apercu) api.apercu(2,fichier).getBody();
                assertEquals(201,api.confirmer(2,fichier,autre.empreinte(),java.util.Set.of("EAU")).getStatusCode().value());
                assertEquals(1,db.queryForObject("select count(*) from vehicule",Integer.class));
                assertNull(db.queryForObject("select quantite_tonne from dechet where id=1",Double.class));
                var nouveau = api.apercuSuppression(2,2025).getBody();
                assertNotEquals(plan.revision(), nouveau.revision());
                assertEquals(409,api.supprimer(2,2025,plan.revision(),false).getStatusCode().value());
                assertEquals(204,api.supprimer(2,2025,nouveau.revision(),false).getStatusCode().value());
                assertEquals(3854,db.queryForObject("select conso_eau from energie_onglet",Integer.class));
                assertEquals(4112,db.queryForObject("select nb_etudiant from general_onglet",Integer.class));
                assertEquals(404,api.apercuSuppression(2,2025).getStatusCode().value());

                // Simulation d'un bilan importé avant V7 (journal absent).
                db.update("update bilan_historique set journal_import=null where entite_id=1 and annee=2025");
                var ancien=api.apercuSuppression(1,2025).getBody();
                assertFalse(ancien.journalDisponible());
                assertEquals(409,api.supprimer(1,2025,ancien.revision(),true).getStatusCode().value());
                assertEquals(204,api.supprimer(1,2025,ancien.revision(),false).getStatusCode().value());
                assertEquals(404,api.consulter(1,2025).getStatusCode().value());
            } finally { connexion.rollback(); }
        }
    }
    private static void verifierDetails(tcucl.back_tcucl.dto.SyntheseEGESResultatDto synth) {
        assertTrue(synth.isBilanHistorique());
        assertEquals(0f,synth.getEmissionDirecteCombustion());
        assertNull(synth.getEmissionDirecteHorsEnergie());
        assertEquals(82.3306,synth.getEmissionIndirecteConsoElec(),0.001);
        assertEquals(800.4500,synth.getDeplacementDomicileTravail(),0.001);
        assertEquals(2669.483677,synth.getBilanCarboneTotalScope(),0.001);
        assertEquals(3384.483677,synth.getBilanCarboneTotalGlobal(),0.001);
        assertEquals(9772f,synth.getSurfaceTotaleBatiments());
        assertEquals(346.345,synth.getBilanCarboneTotalParM2(),0.001);
        assertEquals(503.991,synth.getConsoEnergieFinaleParM2(),0.001);
        assertEquals(43.41179,synth.getIntensiteCarboneParM2(),0.001);
        assertTrue(synth.getAvertissementsCalcul().stream().anyMatch(a -> a.contains("715.00")));
        assertFalse(synth.isCalculComplet());
    }
}
