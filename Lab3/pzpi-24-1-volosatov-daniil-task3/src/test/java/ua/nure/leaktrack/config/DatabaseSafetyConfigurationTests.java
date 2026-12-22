package ua.nure.leaktrack.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;

class DatabaseSafetyConfigurationTests {
    private static final String URL = "jdbc:postgresql://ep-example.eu-central-1.aws.neon.tech:5432/leaktrack_db"
            + "?currentSchema=public&sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory"
            + "&connectTimeout=10&socketTimeout=30&tcpKeepAlive=true&channelBinding=require";

    private void check(MockEnvironment environment) {
        DatabaseSafetyConfiguration.dedicatedDatabaseGuard(environment)
                .postProcessBeanFactory(new DefaultListableBeanFactory());
    }
    private MockEnvironment render() {
        var environment = new MockEnvironment().withProperty("spring.datasource.url", URL);
        environment.setActiveProfiles("render");
        return environment;
    }
    @Test void deploymentTargetRequiresTheRenderProfile() {
        assertThatIllegalArgumentException().isThrownBy(() -> check(new MockEnvironment().withProperty("spring.datasource.url", URL)));
        assertThatCode(() -> check(render())).doesNotThrowAnyException();
    }
    @Test void localTlsProfileRemainsIndependent() {
        var environment = new MockEnvironment().withProperty("spring.datasource.url", "jdbc:postgresql://localhost/leaktrack_lab3_db?sslmode=disable");
        environment.setActiveProfiles("tls");
        assertThatCode(() -> check(environment)).doesNotThrowAnyException();
    }
    @Test void localTlsResourceRetainsItsIndependentSecureSettings() throws Exception {
        var source = new org.springframework.boot.env.YamlPropertySourceLoader().load("tls",
                new org.springframework.core.io.ClassPathResource("application-tls.yml")).getFirst();
        var environment = new MockEnvironment();
        environment.getPropertySources().addFirst(source);
        assertThat(environment.getProperty("server.ssl.enabled",Boolean.class)).isTrue();
        assertThat(environment.getProperty("server.servlet.session.cookie.secure",Boolean.class)).isTrue();
        assertThat(environment.getProperty("server.port",Integer.class)).isEqualTo(8443);
    }
    @Test void renderRejectsLocalTlsAndTestTargets() {
        var environment = render();
        environment.setActiveProfiles("render", "tls");
        assertThatIllegalArgumentException().isThrownBy(() -> check(environment));
        environment.setActiveProfiles("render");
        environment.withProperty("spring.datasource.url", URL.replace("/leaktrack_db", "/leaktrack_lab3_test_db"));
        assertThatIllegalArgumentException().isThrownBy(() -> check(environment));
    }
}
