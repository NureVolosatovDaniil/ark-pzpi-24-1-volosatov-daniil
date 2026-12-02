package ua.nure.leaktrack;

import jakarta.persistence.EntityManager;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import ua.nure.leaktrack.persistence.repository.*;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
        "leaktrack.bootstrap-admin.enabled=false"
})
@AutoConfigureMockMvc
@MockitoBean(types = {EntityManager.class, DetectionEvidenceRepository.class, UserRepository.class, BuildingRepository.class,
        ZoneRepository.class, DeviceRepository.class, SensorReadingRepository.class,
        DetectionRuleRepository.class, IncidentRepository.class, IncidentStatusHistoryRepository.class,
        ResidentReportRepository.class, WorkOrderRepository.class, RepairRecordRepository.class,
        SubscriptionPlanRepository.class, BuildingSubscriptionRepository.class, UserBuildingAccessRepository.class})
abstract class ApiTestSupport {
}