package ua.nure.leaktrack.persistence;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class DedicatedPostgresTestDatabaseTests {

    @Test
    void explicitDedicatedPostgresUrlIsAccepted() {
        assertThat(DedicatedPostgresTestDatabase.validateUrl(
                "jdbc:postgresql://localhost:5432/leaktrack_lab3_test?currentSchema=public&sslmode=disable"))
                .isEqualTo("leaktrack_lab3_test");
    }

    @Test
    void approvedDedicatedDatabaseNameIsAccepted() {
        assertThat(DedicatedPostgresTestDatabase.validateUrl(
                "jdbc:postgresql://localhost:5432/leaktrack_lab3_test_db?currentSchema=public&sslmode=disable"))
                .isEqualTo("leaktrack_lab3_test_db");
    }

    @Test
    void developmentDatabaseAndImplicitTargetsAreRejected() {
        for (String url : new String[]{
                "jdbc:postgresql://localhost:5432/leaktrack_db",
                "jdbc:postgresql://localhost:5432/leaktrack_test_db",
                "jdbc:postgresql://localhost:5432/leaktrack_lab3_test_db?dbname=leaktrack_db",
                "jdbc:postgresql:leaktrack_lab3_test",
                "jdbc:h2:mem:leaktrack_lab3_test",
                "jdbc:postgresql://localhost:5432/leaktrack_lab3_test?dbname=leaktrack_db",
                "jdbc:postgresql://localhost:5432/leaktrack_lab3_test?service=development"}) {
            assertThatIllegalArgumentException().isThrownBy(
                    () -> DedicatedPostgresTestDatabase.validateUrl(url));
        }
    }

    @Test
    void credentialsAreNotAcceptedInUrl() {
        for (String url : new String[]{
                "jdbc:postgresql://user:secret@localhost:5432/leaktrack_lab3_test",
                "jdbc:postgresql://localhost:5432/leaktrack_lab3_test?password=secret",
                "jdbc:postgresql://localhost:5432/leaktrack_lab3_test?%75ser=example"}) {
            assertThatIllegalArgumentException().isThrownBy(
                    () -> DedicatedPostgresTestDatabase.validateUrl(url));
        }
    }
}