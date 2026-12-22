package ua.nure.leaktrack.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

class ArchiveTransportTests {
    @TempDir Path directory;
    private final DatabaseTarget target = new DatabaseTarget("ep-example.eu-central-1.aws.neon.tech",5432,"leaktrack_db");
    @Test void nativeToolsReceiveExplicitTlsDespiteContaminatedInheritedEnvironment() throws Exception {
        Path ca = Files.writeString(directory.resolve("public-ca.pem"), "public test fixture");
        var inherited = Map.of("PATH","tools","PGSERVICEFILE","untrusted","PGDATABASE","other",
                "PGSSLMODE","disable","PGSSLROOTCERT","untrusted","pgoptions","untrusted");
        var actual = BackupService.toolEnvironment(inherited,target,"archive","synthetic", "verify-full",ca.toString(),"require",true);
        assertThat(actual).containsEntry("PATH","tools").containsEntry("PGDATABASE","leaktrack_db")
                .containsEntry("PGSSLMODE","verify-full").containsEntry("PGSSLROOTCERT",ca.toAbsolutePath().toString())
                .containsEntry("PGCHANNELBINDING","require").containsEntry("PGCONNECT_TIMEOUT","10")
                .doesNotContainKeys("PGSERVICEFILE","pgoptions");
        assertThat(inherited).containsEntry("PGSSLMODE","disable");
    }
    @Test void remoteArchivesCannotDowngradeTlsOrOmitTheCa() throws Exception {
        String ca = Files.writeString(directory.resolve("public-ca.pem"), "public test fixture").toString();
        assertThatIllegalArgumentException().isThrownBy(()->BackupService.toolEnvironment(Map.of(),target,"u","p","prefer",ca,"require",true));
        assertThatIllegalArgumentException().isThrownBy(()->BackupService.toolEnvironment(Map.of(),target,"u","p","verify-full","","require",true));
        assertThatIllegalArgumentException().isThrownBy(()->BackupService.toolEnvironment(Map.of(),target,"u","p","verify-full",ca,"prefer",true));
        assertThatIllegalArgumentException().isThrownBy(()->BackupService.toolEnvironment(Map.of(),target,"u","p","verify-full",ca+".missing","require",true));
    }
    @Test void existingLocalArchiveTransportRemainsAvailable() {
        assertThat(BackupService.toolEnvironment(Map.of(),new DatabaseTarget("localhost",5432,"leaktrack_lab3_test_db"),
                "u","p","prefer","","prefer",false)).containsEntry("PGCONNECT_TIMEOUT","5").doesNotContainKey("PGSSLROOTCERT");
    }
}
