package ua.nure.leaktrack.service;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class DatabaseTargetTests {
    private static final String REMOTE = "jdbc:postgresql://ep-example.eu-central-1.aws.neon.tech:5432/leaktrack_db"
            + "?currentSchema=public&sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory"
            + "&connectTimeout=10&socketTimeout=30&tcpKeepAlive=true&channelBinding=require";
    @Test void configuredDriverSupportsTheRequiredTransportOptions() {
        assertThat(org.postgresql.PGProperty.CHANNEL_BINDING.getName()).isEqualTo("channelBinding");
        assertThat(javax.net.ssl.SSLSocketFactory.class.isAssignableFrom(org.postgresql.ssl.DefaultJavaSSLFactory.class)).isTrue();
    }
    @Test void directVerifiedDeploymentTargetIsAccepted() {
        assertThat(DatabaseTarget.remote(REMOTE,Set.of("leaktrack_db")).database()).isEqualTo("leaktrack_db");
    }
    @ParameterizedTest @ValueSource(strings={"sslmode=disable","sslmode=require","sslmode=verify-full ",
            "channelBinding=prefer","channelBinding=disable","connectTimeout=0","socketTimeout=0",
            "sslfactory=org.postgresql.ssl.NonValidatingFactory","tcpKeepAlive=false"})
    void deploymentRejectsInsecureOrUnboundedSettings(String replacement) {
        String key=replacement.substring(0,replacement.indexOf('='));
        String url=REMOTE.replaceFirst(key+"=[^&]*",replacement.replace(" ","%20"));
        assertThatIllegalArgumentException().isThrownBy(()->DatabaseTarget.remote(url,Set.of("leaktrack_db")));
    }
    @Test void deploymentRejectsDuplicateParametersPoolersAndCustomVerifiers() {
        for(String url:java.util.List.of(REMOTE+"&SSLMode=disable", REMOTE+"&sslhostnameverifier=custom",
                REMOTE.replace("ep-example.","ep-example-pooler."),REMOTE.replace(".neon.tech", ".example.invalid"))) {
            assertThatIllegalArgumentException().isThrownBy(()->DatabaseTarget.remote(url,Set.of("leaktrack_db")));
        }
        assertThatIllegalArgumentException().isThrownBy(()->DatabaseTarget.remote(REMOTE,Set.of("leaktrack_lab3_recovery_db")));
    }
    @Test void dedicatedTargetIsParsedWithoutCredentials() {
        assertThat(DatabaseTarget.parse("jdbc:postgresql://localhost:5432/leaktrack_lab3_db?sslmode=disable",Set.of("leaktrack_lab3_db")))
                .isEqualTo(new DatabaseTarget("localhost",5432,"leaktrack_lab3_db"));
    }
    @ParameterizedTest @ValueSource(strings={"jdbc:postgresql://localhost/leaktrack_db",
            "jdbc:postgresql://localhost/leaktrack_test_db","jdbc:postgresql://localhost/leaktrack_lab3_db?dbname=leaktrack_db",
            "jdbc:postgresql://localhost/leaktrack_lab3_db?%75ser=example","jdbc:postgresql://user:secret@localhost/leaktrack_lab3_db",
            "jdbc:postgresql:leaktrack_lab3_db","jdbc:postgresql://localhost/leaktrack_lab3_db?options=-csearch_path=other"})
    void ambiguousOrForeignTargetsAreRejected(String url) {
        assertThatIllegalArgumentException().isThrownBy(()->DatabaseTarget.parse(url,Set.of("leaktrack_lab3_db")));
    }
}
