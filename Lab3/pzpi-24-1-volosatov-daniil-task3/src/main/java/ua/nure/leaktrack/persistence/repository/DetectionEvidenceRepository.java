package ua.nure.leaktrack.persistence.repository;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import ua.nure.leaktrack.persistence.entity.DetectionEvidence;
public interface DetectionEvidenceRepository extends JpaRepository<DetectionEvidence, UUID>, JpaSpecificationExecutor<DetectionEvidence> { }
