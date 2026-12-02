package ua.nure.leaktrack.service;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import ua.nure.leaktrack.dto.CreateSensorReadingRequest;
import ua.nure.leaktrack.persistence.entity.*;
import ua.nure.leaktrack.exception.ApiException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class DeviceAuthenticationServiceTests {
    EntityManager em=mock(EntityManager.class);AccessService access=mock(AccessService.class);
    MonitoringService monitoring=mock(MonitoringService.class);
    BCryptPasswordEncoder encoder=new BCryptPasswordEncoder(4);DeviceAuthenticationService service;
    UUID id=UUID.randomUUID();String secret="Synthetic-device-secret-with-32-characters";Device device;
    @BeforeEach void setup() {
        service=new DeviceAuthenticationService(em,encoder,access,monitoring);
        device=new Device("Synthetic","ACTIVE",new Zone("Synthetic",null));device.setCredentialHash(encoder.encode(secret));
    }
    CreateSensorReadingRequest request() {return new CreateSensorReadingRequest("event",Instant.parse("2026-01-01T00:00:00Z"),true,null,null,null);}
    @Test void missingOrWrongCredentialsCannotSubmit() {
        assertThatThrownBy(()->service.submit(id,null,request())).isInstanceOf(ApiException.class);
        when(em.find(Device.class,id)).thenReturn(device);
        assertThatThrownBy(()->service.submit(id,"incorrect",request())).isInstanceOf(ApiException.class);
        verifyNoInteractions(monitoring);
    }
    @Test void disabledDeviceCannotSubmitEvenWithCorrectKey() {
        device.setDeviceStatus("INACTIVE");when(em.find(Device.class,id)).thenReturn(device);
        assertThatThrownBy(()->service.submit(id,secret,request())).isInstanceOf(ApiException.class);verifyNoInteractions(monitoring);
    }
    @Test void validKeyUsesLockedValidatedIngestion() {
        when(em.find(Device.class,id)).thenReturn(device);var request=request();service.submit(id,secret,request);
        verify(em).refresh(device,LockModeType.PESSIMISTIC_WRITE);verify(monitoring).ingestValidated(id,request);
    }
    @Test void rotatedCredentialsAreHashedAndRequireAdministrator() {
        when(em.find(Device.class,id,LockModeType.PESSIMISTIC_WRITE)).thenReturn(device);service.rotate(id,secret);
        verify(access).require(UserRole.ADMINISTRATOR);assertThat(device.getCredentialHash()).isNotEqualTo(secret);
        assertThat(encoder.matches(secret,device.getCredentialHash())).isTrue();
    }
}
