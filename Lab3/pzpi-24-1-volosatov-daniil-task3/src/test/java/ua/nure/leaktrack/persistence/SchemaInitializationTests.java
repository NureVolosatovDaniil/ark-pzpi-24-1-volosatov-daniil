package ua.nure.leaktrack.persistence;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "LEAKTRACK_LAB3_API_TESTS", matches = "(?i)true")
class SchemaInitializationTests {
    @Test void initializedDedicatedTestSchemaIsRejectedBeforeAnyDdl() throws Exception {
        String url = System.getenv("LEAKTRACK_LAB3_TEST_DB_URL");
        assertThat(DedicatedPostgresTestDatabase.validateUrl(url)).isEqualTo("leaktrack_lab3_test_db");
        var credentials = new Properties();
        credentials.setProperty("user",System.getenv("LEAKTRACK_LAB3_TEST_DB_USERNAME"));
        credentials.setProperty("password",System.getenv("LEAKTRACK_LAB3_TEST_DB_PASSWORD"));
        try (var connection = DriverManager.getConnection(url,credentials)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                try (var before = statement.executeQuery("SELECT count(*) FROM pg_tables WHERE schemaname='public'")) {
                    before.next();assertThat(before.getInt(1)).isEqualTo(15);
                }
                assertThatThrownBy(() -> statement.execute(Files.readString(Path.of("database/schema.sql"))))
                        .isInstanceOf(java.sql.SQLException.class).hasMessageContaining("empty public application schema");
                connection.rollback();
                try (var after = statement.executeQuery("SELECT count(*) FROM pg_tables WHERE schemaname='public'")) {
                    after.next();assertThat(after.getInt(1)).isEqualTo(15);
                }
            } finally {
                connection.rollback();
            }
        }
    }
}
