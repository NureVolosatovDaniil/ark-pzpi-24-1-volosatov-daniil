package ua.nure.leaktrack.service;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.core.io.DefaultResourceLoader;
import ua.nure.leaktrack.exception.ApiException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class AdministrationSafetyTests {
    @Test void recoveryOmitsOnlyTheAlreadyExistingPublicSchemaCreation() {
        var input=java.util.List.of("; Archive contents","5; 2615 2200 SCHEMA - public pg_database_owner",
                "201; 1259 2201 TABLE public building owner","202; 0 2201 TABLE DATA public building owner");
        assertThat(BackupService.restoreContents(input)).containsExactly(input.get(0),input.get(2),input.get(3));
    }
    @Test void backupsAreDisabledUntilExplicitlyEnabled() {
        AccessService access=mock(AccessService.class);BackupService service=new BackupService(new MockEnvironment(),access);
        assertThatThrownBy(service::create).isInstanceOf(ApiException.class);
        verify(access).require(ua.nure.leaktrack.persistence.entity.UserRole.ADMINISTRATOR);
    }
    @Test void recoveryCannotDefaultToTheRunningDatabase() {
        var env=new MockEnvironment().withProperty("leaktrack.backup.enabled","true");
        var service=new BackupService(env,mock(AccessService.class));
        assertThatThrownBy(()->service.recover(UUID.randomUUID())).isInstanceOf(ApiException.class).extracting("code").isEqualTo("ACCESS_DENIED");
    }
    @Test void tlsStatusIsAdministratorOnlyAndDoesNotExposeConfigurationSecrets() {
        var access=mock(AccessService.class);
        var service=new TlsAdministrationService(new MockEnvironment().withProperty("server.ssl.key-store-password","synthetic-private"),
                new DefaultResourceLoader(),access);
        assertThat(service.inspect().enabled()).isFalse();
        assertThat(service.inspect().toString()).doesNotContain("synthetic-private");
        verify(access,times(2)).require(ua.nure.leaktrack.persistence.entity.UserRole.ADMINISTRATOR);
    }
}
