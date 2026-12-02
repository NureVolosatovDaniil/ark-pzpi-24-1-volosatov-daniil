package ua.nure.leaktrack.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.nure.leaktrack.dto.CreateSensorReadingRequest;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.Device;
import static ua.nure.leaktrack.persistence.entity.UserRole.ADMINISTRATOR;

@Service
public class DeviceAuthenticationService {
    private final EntityManager em;
    private final PasswordEncoder encoder;
    private final AccessService access;
    private final MonitoringService monitoring;
    private final String dummyHash;
    public DeviceAuthenticationService(EntityManager em, PasswordEncoder encoder, AccessService access, MonitoringService monitoring) {
        this.em=em;this.encoder=encoder;this.access=access;this.monitoring=monitoring;
        this.dummyHash=encoder.encode(UUID.randomUUID().toString());
    }
    @Transactional
    public void rotate(UUID id,String secret) {
        access.require(ADMINISTRATOR);
        if (secret==null || secret.isBlank() || secret.length()<32 || secret.getBytes(StandardCharsets.UTF_8).length>72)
            throw ApiException.invalid("INVALID_DEVICE_CREDENTIAL");
        Device device=em.find(Device.class,id,LockModeType.PESSIMISTIC_WRITE);
        if (device==null) throw ApiException.notFound();
        device.setCredentialHash(encoder.encode(secret));
    }
    @Transactional
    public MonitoringService.ReadingResult submit(UUID id,String secret,CreateSensorReadingRequest request) {
        if (secret==null || secret.isBlank() || secret.getBytes(StandardCharsets.UTF_8).length>72) throw ApiException.unauthorized();
        Device device=em.find(Device.class,id);
        String hash=device==null || device.getCredentialHash()==null ? dummyHash : device.getCredentialHash();
        boolean valid=encoder.matches(secret,hash);
        if (!valid || device==null || device.getCredentialHash()==null || !"ACTIVE".equals(device.getDeviceStatus()))
            throw ApiException.unauthorized();
        // Recheck credentials and status after acquiring the same locks as ingestion.
        em.find(ua.nure.leaktrack.persistence.entity.Zone.class,device.getZone().getZoneId(),LockModeType.PESSIMISTIC_WRITE);
        em.refresh(device,LockModeType.PESSIMISTIC_WRITE);
        if (!"ACTIVE".equals(device.getDeviceStatus()) || !encoder.matches(secret,device.getCredentialHash())) throw ApiException.unauthorized();
        return monitoring.ingestValidated(id,request);
    }
}
