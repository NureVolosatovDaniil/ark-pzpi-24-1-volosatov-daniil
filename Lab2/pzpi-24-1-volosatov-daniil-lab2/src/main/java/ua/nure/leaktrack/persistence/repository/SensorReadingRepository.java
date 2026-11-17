package ua.nure.leaktrack.persistence.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import ua.nure.leaktrack.persistence.entity.SensorReading;

public interface SensorReadingRepository extends JpaRepository<SensorReading, UUID>, JpaSpecificationExecutor<SensorReading> {
    Optional<SensorReading> findByDevice_DeviceIdAndEventIdentifier(UUID deviceId, String eventIdentifier);
}