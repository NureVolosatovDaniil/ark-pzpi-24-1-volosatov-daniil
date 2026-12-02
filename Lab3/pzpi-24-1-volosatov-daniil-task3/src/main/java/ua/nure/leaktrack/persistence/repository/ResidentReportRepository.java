package ua.nure.leaktrack.persistence.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import ua.nure.leaktrack.persistence.entity.ResidentReport;

public interface ResidentReportRepository extends JpaRepository<ResidentReport, UUID>, JpaSpecificationExecutor<ResidentReport> {
}