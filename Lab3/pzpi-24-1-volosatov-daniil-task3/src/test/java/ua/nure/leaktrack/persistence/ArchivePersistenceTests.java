package ua.nure.leaktrack.persistence;
import java.util.*;
import java.sql.DriverManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ContextConfiguration;
import ua.nure.leaktrack.service.BackupService;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="LEAKTRACK_LAB3_ARCHIVE_TESTS",matches="(?i)true")
@SpringBootTest(properties={"leaktrack.bootstrap-admin.enabled=false","leaktrack.backup.enabled=true","leaktrack.recovery.enabled=true"})
@ContextConfiguration(initializers=DedicatedPostgresTestDatabase.class)
class ArchivePersistenceTests {
    @Autowired BackupService backups;@Autowired JdbcTemplate jdbc;@Autowired Environment env;
    @Test void nativeArchiveCanRecoverAllTablesIntoAnEmptyDedicatedDatabase() throws Exception {
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO public.\"user\" (user_id,user_full_name,user_email,user_password_hash,user_role,user_status) VALUES (?,?,?,?,?,?)",
                id,"Synthetic archive administrator","archive-"+id+"@example.invalid","synthetic-hash","ADMINISTRATOR","ACTIVE");
        var context=SecurityContextHolder.createEmptyContext();context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(id.toString(),null,List.of()));
        SecurityContextHolder.setContext(context);
        try {
            var archive=backups.create();assertThat(archive.bytes()).isPositive();backups.recover(archive.id());
            var credentials=new Properties();credentials.setProperty("user",env.getRequiredProperty("leaktrack.recovery.username"));
            credentials.setProperty("password",env.getRequiredProperty("leaktrack.recovery.password"));
            try(var connection=DriverManager.getConnection(env.getRequiredProperty("leaktrack.recovery.url"),credentials)) {
                var restored=new JdbcTemplate(new SingleConnectionDataSource(connection,true));ApprovedSchema.assertDatabaseMatches(restored);
                for(String table:ApprovedSchema.read().keySet()) {
                    String query="SELECT count(*) FROM public.\""+table+"\"";
                    assertThat(restored.queryForObject(query,Long.class)).isEqualTo(jdbc.queryForObject(query,Long.class));
                }
            }
            assertThatThrownBy(()->backups.recover(archive.id())).isInstanceOf(ua.nure.leaktrack.exception.ApiException.class)
                    .extracting("code").isEqualTo("RECOVERY_TARGET_NOT_EMPTY");
        } finally {
            SecurityContextHolder.clearContext();jdbc.update("DELETE FROM public.\"user\" WHERE user_id=?",id);
        }
    }
}
