package ua.nure.leaktrack.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import ua.nure.leaktrack.dto.CreateSensorReadingRequest;
import ua.nure.leaktrack.persistence.entity.*;
import ua.nure.leaktrack.service.MonitoringService;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="LEAKTRACK_LAB3_API_TESTS",matches="(?i)true")
@SpringBootTest(properties="leaktrack.bootstrap-admin.enabled=false")
@ContextConfiguration(initializers=DedicatedPostgresTestDatabase.class)
class DetectionConcurrencyTests {
    @Autowired PlatformTransactionManager manager;@Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;@Autowired MonitoringService monitoring;
    UUID buildingId,zoneId,userId;List<UUID> devices=new ArrayList<>();
    @BeforeEach void fixture() {
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            Building building=new Building("Synthetic concurrent building","Synthetic");em.persist(building);buildingId=building.getBuildingId();
            Zone zone=new Zone("Synthetic concurrent zone",building);em.persist(zone);zoneId=zone.getZoneId();
            User user=new User("Synthetic concurrency","concurrent-"+UUID.randomUUID()+"@example.invalid","synthetic-hash",UserRole.ADMINISTRATOR,"ACTIVE");
            em.persist(user);userId=user.getUserId();
            em.persist(new DetectionRule("LEAK_SIGNAL","EQ",BigDecimal.ONE,zone));
            for(int index=0;index<4;index++) {Device device=new Device("concurrent-"+UUID.randomUUID(),"ACTIVE",zone);em.persist(device);devices.add(device.getDeviceId());}
        });
    }
    @AfterEach void cleanupOnlyOwnedSyntheticRecords() {
        if(zoneId==null)return;
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            jdbc.update("DELETE FROM detection_evidence WHERE incident_id IN (SELECT incident_id FROM incident WHERE zone_id=?)",zoneId);
            jdbc.update("DELETE FROM incident_status_history WHERE incident_id IN (SELECT incident_id FROM incident WHERE zone_id=?)",zoneId);
            jdbc.update("DELETE FROM sensor_reading WHERE device_id IN (SELECT device_id FROM device WHERE zone_id=?)",zoneId);
            jdbc.update("DELETE FROM incident WHERE zone_id=?",zoneId);jdbc.update("DELETE FROM detection_rule WHERE zone_id=?",zoneId);
            jdbc.update("DELETE FROM device WHERE zone_id=?",zoneId);jdbc.update("DELETE FROM zone WHERE zone_id=?",zoneId);
            jdbc.update("DELETE FROM building WHERE building_id=?",buildingId);jdbc.update("DELETE FROM public.\"user\" WHERE user_id=?",userId);
        });
    }
    @Test void concurrentEventsAndRetriesCreateOneActiveIncidentAndOneReadingPerDevice() throws Exception {
        Instant measuredAt=Instant.now().minusSeconds(1);CountDownLatch start=new CountDownLatch(1);
        List<Future<Boolean>> results=new ArrayList<>();long began=System.nanoTime();
        try(ExecutorService executor=Executors.newFixedThreadPool(4)) {
            for(int index=0;index<8;index++) {UUID deviceId=devices.get(index%devices.size());
                results.add(executor.submit(()-> {
                    start.await();var context=SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(userId.toString(),null,List.of()));
                    SecurityContextHolder.setContext(context);
                    try {return monitoring.ingest(deviceId,new CreateSensorReadingRequest("same-event",measuredAt,true,null,null,null)).created();}
                    finally {SecurityContextHolder.clearContext();}
                }));
            }
            start.countDown();int created=0;for(var result:results) if(result.get(30,TimeUnit.SECONDS))created++;
            assertThat(created).isEqualTo(4);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM incident WHERE zone_id=?",Long.class,zoneId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM detection_evidence e JOIN incident i ON e.incident_id=i.incident_id WHERE i.zone_id=?",Long.class,zoneId)).isEqualTo(4);
        System.out.println("Concurrent synthetic ingestion milliseconds: "+TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-began));
    }
}
