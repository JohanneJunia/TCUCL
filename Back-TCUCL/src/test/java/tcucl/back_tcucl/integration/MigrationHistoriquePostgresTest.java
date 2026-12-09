package tcucl.back_tcucl.integration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "TCUCL_TEST_MIGRATION_JDBC_URL", matches = "jdbc:postgresql:.+")
class MigrationHistoriquePostgresTest {

    @Test
    void i30_laMigrationPreserveLesDonneesHistoriquesDeV1() throws SQLException {
        var serveur = connexion();
        String nomBase = "tcucl_migration_" + UUID.randomUUID().toString().replace("-", "");

        // V1 qualifie ses objets avec public. Une base temporaire permet de tester le vrai script.
        try (var administration = serveur.getConnection(); var commande = administration.createStatement()) {
            commande.executeUpdate("CREATE DATABASE " + nomBase);
            try {
                var baseTemporaire = connexion();
                baseTemporaire.setDatabaseName(nomBase);
                verifierMigrationSurBasePeuplee(baseTemporaire);
            } finally {
                commande.executeUpdate("DROP DATABASE " + nomBase);
            }
        }
    }

    private static void verifierMigrationSurBasePeuplee(PGSimpleDataSource base) {
        Flyway.configure().dataSource(base).locations("classpath:db/migration").target("1").load().migrate();
        var jdbc = new JdbcTemplate(base);
        jdbc.update("""
                insert into facteurs_emission (id, categorie, type, unite, facteur_emission)
                values (-301, 'Facteur historique', 'Gaz', 'kWh', 123)
                """);
        jdbc.update("insert into dechet (id, quantite_tonne, valeur_enum_traitement) values (-302, 4, 0)");
        jdbc.update("insert into dechet_onglet (id, ordures_menageres_id) values (-303, -302)");
        jdbc.update("insert into achat_restauration (id, nombre_repas_servis_repas_moyen) values (-304, 70)");

        var flyway = Flyway.configure().dataSource(base).locations("classpath:db/migration").load();
        flyway.migrate();
        flyway.validate();

        assertThat(jdbc.queryForObject("select annee_validite from facteurs_emission where id = -301", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("select facteur_emission from facteurs_emission where id = -301", Float.class))
                .isEqualTo(123f);
        assertThat(jdbc.queryForObject("""
                select d.quantite_tonne from dechet d join dechet_onglet o on o.ordures_menageres_id = d.id
                where o.id = -303
                """, Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForList("select code from categorie_dechet", String.class))
                .contains("BIO_COMPOST", "DANG_INCIN");
        assertThat(jdbc.queryForObject("""
                select nombre_repas_servis_repas_moyen from achat_restauration where id = -304
                """, Integer.class)).isEqualTo(70);

        assertThat(jdbc.queryForObject("select bilan_carbone_total from achat_restauration where id = -304", Float.class))
                .isNull();
    }

    private static PGSimpleDataSource connexion() {
        var source = new PGSimpleDataSource();
        source.setURL(System.getenv("TCUCL_TEST_MIGRATION_JDBC_URL"));
        source.setUser(System.getenv().getOrDefault("TCUCL_TEST_DB_USER", "postgres"));
        source.setPassword(System.getenv().getOrDefault("TCUCL_TEST_DB_PASSWORD", ""));
        return source;
    }
}
