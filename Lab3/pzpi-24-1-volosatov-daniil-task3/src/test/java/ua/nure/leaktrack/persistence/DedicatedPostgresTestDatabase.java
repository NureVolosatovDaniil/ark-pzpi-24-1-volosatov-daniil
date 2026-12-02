package ua.nure.leaktrack.persistence;

import java.net.URI;
import java.sql.DriverManager;
import java.util.Map;
import java.util.Properties;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/** Fails before application startup if a write-test target is not explicitly dedicated. */
public final class DedicatedPostgresTestDatabase
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        String url = required("LEAKTRACK_LAB3_TEST_DB_URL");
        String database = validateUrl(url);
        String username = required("LEAKTRACK_LAB3_TEST_DB_USERNAME");
        String password = required("LEAKTRACK_LAB3_TEST_DB_PASSWORD");
        Properties credentials = new Properties();
        credentials.setProperty("user", username);
        credentials.setProperty("password", password);
        try (var connection = DriverManager.getConnection(url, credentials)) {
            connection.setReadOnly(true);
            var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            if (!database.equals(jdbc.queryForObject("SELECT current_database()", String.class))
                    || !"public".equals(jdbc.queryForObject("SELECT current_schema()", String.class))) {
                throw new IllegalStateException("Write tests require the dedicated database and public schema");
            }
            // Verify the actual schema before Hibernate startup or any test writes.
            ApprovedSchema.assertDatabaseMatches(jdbc);
        } catch (java.sql.SQLException exception) {
            // Avoid including driver messages that could contain connection details.
            throw new IllegalStateException("Cannot verify dedicated PostgreSQL test database; SQL state "
                    + exception.getSQLState());
        }
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                "dedicatedPostgresTests", Map.of(
                        "spring.datasource.url", url,
                        "spring.datasource.username", username,
                        "spring.datasource.password", password,
                        "spring.jpa.hibernate.ddl-auto", "validate",
                        "spring.sql.init.mode", "never")));
    }

    static String validateUrl(String url) {
        if (!url.startsWith("jdbc:postgresql://")) {
            throw new IllegalArgumentException("Write tests require an explicit PostgreSQL network URL");
        }
        URI target;
        try {
            target = URI.create(url.substring("jdbc:".length()));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Invalid PostgreSQL test URL");
        }
        String path = target.getPath();
        String query = target.getQuery();
        if (target.getHost() == null || target.getUserInfo() != null
                || target.getFragment() != null || path == null
                || !((path.equals("/leaktrack_lab3_test_db") || path.equals("/leaktrack_lab3_test")) || path.matches("/leaktrack_lab3_[a-zA-Z0-9_]+_test"))
                || (query != null && java.util.regex.Pattern.compile(
                        "(?i)(^|&)(user|password|service|dbname|host|port)=").matcher(query).find())) {
            throw new IllegalArgumentException(
                    "Use leaktrack_lab3_test_db or a database whose name ends in _test, with credentials in separate variables");
        }
        return path.substring(1);
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Required environment variable is missing: " + name);
        }
        return value;
    }
}