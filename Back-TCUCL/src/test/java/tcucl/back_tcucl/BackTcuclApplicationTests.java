package tcucl.back_tcucl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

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
@EnabledIfEnvironmentVariable(named = "TCUCL_TEST_JDBC_URL", matches = "jdbc:postgresql:.+")
class BackTcuclApplicationTests {

    @Test
    void contextLoads() {
    }
}
