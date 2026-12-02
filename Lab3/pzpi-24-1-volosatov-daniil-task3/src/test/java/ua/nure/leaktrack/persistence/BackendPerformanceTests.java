package ua.nure.leaktrack.persistence;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import ua.nure.leaktrack.persistence.entity.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named="LEAKTRACK_LAB3_PERFORMANCE_TESTS",matches="(?i)true")
@SpringBootTest(properties="leaktrack.bootstrap-admin.enabled=false")
@AutoConfigureMockMvc
@ContextConfiguration(initializers=DedicatedPostgresTestDatabase.class)
class BackendPerformanceTests {
    @Autowired EntityManager em;@Autowired PlatformTransactionManager manager;
    @Autowired MockMvc mvc;@Autowired JdbcTemplate jdbc;@Autowired PasswordEncoder encoder;
    UUID buildingId;List<UUID> devices=new ArrayList<>(),users=new ArrayList<>();
    String secret="Synthetic-performance-device-key-with-32-characters";
    @BeforeEach void fixture() {
        String hash=encoder.encode(secret);
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            Building building=new Building("Synthetic performance building","Synthetic");em.persist(building);buildingId=building.getBuildingId();
            for(int index=0;index<3;index++) {
                Zone zone=new Zone("Synthetic performance zone "+index,building);em.persist(zone);
                Device device=new Device("performance-"+UUID.randomUUID(),"ACTIVE",zone);device.setCredentialHash(hash);em.persist(device);devices.add(device.getDeviceId());
                em.persist(new DetectionRule("LEAK_SIGNAL","EQ",BigDecimal.ONE,zone));
            }
            for(int index=0;index<10;index++) {
                User user=new User("Synthetic performance user","performance-"+UUID.randomUUID()+"@example.invalid","synthetic-hash",UserRole.ADMINISTRATOR,"ACTIVE");
                em.persist(user);users.add(user.getUserId());
            }
        });
    }
    @AfterEach void cleanupOnlyOwnedSyntheticRecords() {
        if(buildingId==null)return;
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            jdbc.update("DELETE FROM detection_evidence WHERE incident_id IN (SELECT i.incident_id FROM incident i JOIN zone z ON i.zone_id=z.zone_id WHERE z.building_id=?)",buildingId);
            jdbc.update("DELETE FROM incident_status_history WHERE incident_id IN (SELECT i.incident_id FROM incident i JOIN zone z ON i.zone_id=z.zone_id WHERE z.building_id=?)",buildingId);
            jdbc.update("DELETE FROM sensor_reading WHERE device_id IN (SELECT d.device_id FROM device d JOIN zone z ON d.zone_id=z.zone_id WHERE z.building_id=?)",buildingId);
            jdbc.update("DELETE FROM incident WHERE zone_id IN (SELECT zone_id FROM zone WHERE building_id=?)",buildingId);
            jdbc.update("DELETE FROM detection_rule WHERE zone_id IN (SELECT zone_id FROM zone WHERE building_id=?)",buildingId);
            jdbc.update("DELETE FROM device WHERE zone_id IN (SELECT zone_id FROM zone WHERE building_id=?)",buildingId);
            jdbc.update("DELETE FROM zone WHERE building_id=?",buildingId);jdbc.update("DELETE FROM building WHERE building_id=?",buildingId);
            for(UUID id:users)jdbc.update("DELETE FROM public.\"user\" WHERE user_id=?",id);
        });
    }
    @Test void serverRequestTargetsAreMeasuredWithThreeDevicesAndTenConcurrentUsers() throws Exception {
        var queryTimes=new ConcurrentLinkedQueue<Long>();var ingestionTimes=new ConcurrentLinkedQueue<Long>();
        var failures=new ConcurrentLinkedQueue<Exception>();var sensors=Executors.newScheduledThreadPool(3);
        try {
            for(UUID device:devices) sensors.scheduleAtFixedRate(()-> {
                try {
                    String body="{\"eventIdentifier\":\""+UUID.randomUUID()+"\",\"measuredAt\":\""+Instant.now().minusMillis(10)+"\",\"leakSignal\":true}";
                    long start=System.nanoTime();
                    mvc.perform(post("/api/v1/iot/devices/"+device+"/readings").header("X-Device-Key",secret)
                            .contentType("application/json").content(body)).andExpect(status().isCreated());
                    ingestionTimes.add(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start));
                } catch(Exception failure) {failures.add(failure);}
            },0,5,TimeUnit.SECONDS);
            try(var workers=Executors.newFixedThreadPool(10)) {
                List<Future<?>> pending=new ArrayList<>();
                for(UUID id:users) pending.add(workers.submit(()-> {
                    try {
                        for(int round=0;round<20;round++) {
                            long start=System.nanoTime();
                            mvc.perform(get("/api/v1/buildings/"+buildingId).with(user(id.toString()))).andExpect(status().isOk());
                            queryTimes.add(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start));Thread.sleep(500);
                        }
                    } catch(Exception failure) {failures.add(failure);}
                }));
                for(var result:pending)result.get(60,TimeUnit.SECONDS);
            }
        } finally {sensors.shutdown();if(!sensors.awaitTermination(10,TimeUnit.SECONDS))sensors.shutdownNow();}
        assertThat(failures).isEmpty();assertThat(queryTimes).hasSize(200);assertThat(ingestionTimes.size()).isGreaterThanOrEqualTo(6);
        var sorted=queryTimes.stream().sorted().toList();long p95=sorted.get((int)Math.ceil(sorted.size()*0.95)-1);
        long maximumIngestion=ingestionTimes.stream().mapToLong(Long::longValue).max().orElseThrow();
        System.out.println("Server-only measured p95 information request milliseconds: "+p95+"; maximum synchronous ingestion/detection milliseconds: "+maximumIngestion);
        assertThat(p95).isLessThanOrEqualTo(2000);assertThat(maximumIngestion).isLessThanOrEqualTo(5000);
    }
}
