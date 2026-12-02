package ua.nure.leaktrack.service;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class DatabaseTargetTests {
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
