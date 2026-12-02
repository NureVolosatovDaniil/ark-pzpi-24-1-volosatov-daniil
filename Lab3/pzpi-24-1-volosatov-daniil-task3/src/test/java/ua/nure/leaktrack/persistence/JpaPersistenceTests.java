package ua.nure.leaktrack.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.JoinColumn;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.hibernate.Hibernate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.support.Repositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import ua.nure.leaktrack.persistence.entity.*;
import ua.nure.leaktrack.persistence.repository.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfEnvironmentVariable(named = "LEAKTRACK_LAB3_JPA_TESTS", matches = "(?i)true")
@SpringBootTest(properties = "leaktrack.bootstrap-admin.enabled=false")
@ContextConfiguration(initializers = DedicatedPostgresTestDatabase.class)
@Transactional
class JpaPersistenceTests {

    private static final Instant MEASURED_AT = Instant.parse("2026-11-17T10:34:56.123456Z");

    @Autowired
    private ApplicationContext context;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private UserRepository users;
    @Autowired
    private DeviceRepository devices;
    @Autowired
    private UserBuildingAccessRepository accesses;
    @Autowired
    private SensorReadingRepository readings;

    @Test
    void allMappedRepositoriesRoundTripEveryColumnAndRelationship() throws Exception {
        List<Object> records = fixture();
        entityManager.flush();
        Map<Class<?>, Map<String, Object>> expected = new LinkedHashMap<>();
        for (Object record : records) {
            expected.put(record.getClass(), snapshot(record));
        }
        assertThat(expected).hasSize(15);

        for (Object record : records) {
            UUID id = identifier(record);
            entityManager.clear();
            Object reloaded = repository(record.getClass()).findById(id).orElseThrow();
            for (Field field : record.getClass().getDeclaredFields()) {
                if (field.isAnnotationPresent(JoinColumn.class)) {
                    field.setAccessible(true);
                    assertThat(Hibernate.isInitialized(field.get(reloaded)))
                            .as(record.getClass().getSimpleName() + "." + field.getName()).isFalse();
                }
            }
            assertThat(snapshot(reloaded)).isEqualTo(expected.get(record.getClass()));
        }
    }

    @Test
    void generatedTimestampsAreReturnedAfterFlushWithoutRefresh() {
        List<Object> records = fixture();
        entityManager.flush();
        Instant databaseNow = jdbc.queryForObject(
                "SELECT CURRENT_TIMESTAMP", (rs, row) -> rs.getTimestamp(1).toInstant());
        assertThat(record(records, User.class).getUserCreatedAt()).isEqualTo(databaseNow);
        assertThat(record(records, Incident.class).getIncidentCreatedAt()).isEqualTo(databaseNow);
        assertThat(record(records, ResidentReport.class).getReportCreatedAt()).isEqualTo(databaseNow);
        assertThat(record(records, DetectionRule.class).getRuleEnabled()).isTrue();
    }

    @Test
    void allNullableColumnsAndRelationshipsCanBeNull() throws Exception {
        List<Object> records = fixture();
        entityManager.flush();
        int nullableCount = 0;
        for (Object record : records) {
            for (Field field : record.getClass().getDeclaredFields()) {
                Column column = field.getAnnotation(Column.class);
                JoinColumn join = field.getAnnotation(JoinColumn.class);
                if ((column != null && column.nullable()) || (join != null && join.nullable())) {
                    field.setAccessible(true);
                    field.set(record, null);
                    nullableCount++;
                }
            }
        }
        assertThat(nullableCount).isEqualTo(23);
        entityManager.flush();
        for (Object record : records) {
            UUID id = identifier(record);
            entityManager.clear();
            Object loaded = repository(record.getClass()).findById(id).orElseThrow();
            for (Field field : record.getClass().getDeclaredFields()) {
                Column column = field.getAnnotation(Column.class);
                JoinColumn join = field.getAnnotation(JoinColumn.class);
                if ((column != null && column.nullable()) || (join != null && join.nullable())) {
                    field.setAccessible(true);
                    assertThat(field.get(loaded)).as(field.getName()).isNull();
                }
            }
        }
    }

    @Test
    void jsonObjectsAndArraysAreStoredAsJsonbAndVerifierRemainsUnconstrained() {
        List<Object> records = fixture();
        entityManager.flush();
        var plan = record(records, SubscriptionPlan.class);
        var report = record(records, ResidentReport.class);
        var repair = record(records, RepairRecord.class);
        assertThat(jdbc.queryForObject(
                "SELECT jsonb_typeof(plan_features) FROM public.subscription_plan WHERE plan_id = ?",
                String.class, plan.getPlanId())).isEqualTo("object");
        assertThat(jdbc.queryForObject(
                "SELECT jsonb_typeof(report_attachments) FROM public.resident_report WHERE report_id = ?",
                String.class, report.getReportId())).isEqualTo("array");
        assertThat(users.findById(repair.getRepairVerifiedBy())).isEmpty();
        UUID verifier = repair.getRepairVerifiedBy();
        entityManager.clear();
        assertThat(this.<RepairRecord>repository(RepairRecord.class).findById(repair.getRepairId()).orElseThrow()
                .getRepairVerifiedBy()).isEqualTo(verifier);
    }

    @Test
    void uniqueLookupMethodsAndPerDeviceEventScopeWork() {
        List<Object> records = fixture();
        entityManager.flush();
        User user = record(records, User.class);
        Device device = record(records, Device.class);
        Building building = record(records, Building.class);
        SensorReading reading = record(records, SensorReading.class);
        assertThat(users.findByUserEmail(user.getUserEmail())).contains(user);
        assertThat(devices.findByDeviceIdentifier(device.getDeviceIdentifier())).contains(device);
        assertThat(accesses.findByUser_UserIdAndBuilding_BuildingId(user.getUserId(), building.getBuildingId()))
                .contains(record(records, UserBuildingAccess.class));
        assertThat(readings.findByDevice_DeviceIdAndEventIdentifier(
                device.getDeviceId(), reading.getEventIdentifier())).contains(reading);
        Device second = save(new Device("test-" + UUID.randomUUID(), "ACTIVE", device.getZone()));
        SensorReading replayOnAnotherDevice = readings.saveAndFlush(
                new SensorReading(reading.getEventIdentifier(), MEASURED_AT, second));
        assertThat(replayOnAnotherDevice.getReadingId()).isNotEqualTo(reading.getReadingId());
    }

    @Test
    void repositoryUpdatesAndDeletesDoNotNeedCascades() {
        Building building = save(new Building("Synthetic building", "Synthetic address"));
        entityManager.flush();
        UUID id = building.getBuildingId();
        building.setBuildingName("Updated synthetic building");
        repository(Building.class).flush();
        entityManager.clear();
        assertThat(this.<Building>repository(Building.class).findById(id).orElseThrow().getBuildingName())
                .isEqualTo("Updated synthetic building");
        repository(Building.class).deleteById(id);
        repository(Building.class).flush();
        assertThat(this.<Building>repository(Building.class).findById(id)).isEmpty();
    }

    // Each invocation gets its own transaction; PostgreSQL failures never share a transaction.
    @ParameterizedTest
    @ValueSource(strings = {"EMAIL", "DEVICE", "ACCESS", "EVENT", "EVIDENCE"})
    void existingUniqueConstraintsRejectDuplicates(String kind) {
        List<Object> records = fixture();
        entityManager.flush();
        User user = record(records, User.class);
        Device device = record(records, Device.class);
        Object duplicate = switch (kind) {
            case "EMAIL" -> new User("Synthetic duplicate", user.getUserEmail(), "synthetic-hash",
                    UserRole.RESIDENT, "ACTIVE");
            case "DEVICE" -> new Device(device.getDeviceIdentifier(), "ACTIVE", device.getZone());
            case "ACCESS" -> new UserBuildingAccess(user, record(records, Building.class));
            case "EVENT" -> new SensorReading(record(records, SensorReading.class).getEventIdentifier(),
                    MEASURED_AT, device);
            case "EVIDENCE" -> new DetectionEvidence(record(records, Incident.class),record(records, SensorReading.class),"Duplicate synthetic evidence");
            default -> throw new IllegalArgumentException("Unknown constraint case");
        };
        assertSqlState("23505", () -> repository(duplicate.getClass()).saveAndFlush(duplicate));
    }

    @ParameterizedTest
    @MethodSource("foreignKeys")
    void existingForeignKeysRejectDanglingReferences(String table, String column, String primaryKey) {
        List<Object> records = fixture();
        entityManager.flush();
        Object source = records.stream().filter(record -> {
            var mapping = record.getClass().getAnnotation(jakarta.persistence.Table.class);
            return mapping.name().replace("\"", "").equals(table);
        }).findFirst().orElseThrow();
        // Identifiers come only from the parsed developer-approved export.
        String update = "UPDATE public.\"" + table + "\" SET \"" + column + "\" = ? WHERE \"" + primaryKey + "\" = ?";
        assertSqlState("23503", () -> jdbc.update(update, UUID.randomUUID(), identifier(source)));
    }

    @Test
    void requiredColumnIsEnforcedByPostgres() {
        Building building = save(new Building("Synthetic", "Synthetic address"));
        entityManager.flush();
        assertSqlState("23502", () -> jdbc.update(
                "UPDATE public.building SET building_name = NULL WHERE building_id = ?", building.getBuildingId()));
    }

    @Test
    void existingRoleCheckRejectsUnknownValues() {
        User user = save(new User("Synthetic", "test-" + UUID.randomUUID() + "@example.invalid",
                "synthetic-hash", UserRole.RESIDENT, "ACTIVE"));
        entityManager.flush();
        assertSqlState("23514", () -> jdbc.update(
                "UPDATE public.\"user\" SET user_role = ? WHERE user_id = ?", "UNKNOWN", user.getUserId()));
    }

    private static Stream<Arguments> foreignKeys() {
        return ApprovedSchema.read().values().stream().flatMap(table -> {
            String pk = table.keys().stream().filter(key -> key.kind().equals("PRIMARY KEY"))
                    .findFirst().orElseThrow().columns().getFirst();
            return table.keys().stream().filter(key -> key.kind().equals("FOREIGN KEY"))
                    .map(key -> Arguments.of(table.name(), key.columns().getFirst(), pk));
        });
    }

    private List<Object> fixture() {
        List<Object> rows = new ArrayList<>();
        Building building = add(rows, new Building("Synthetic building", "Synthetic address"));
        SubscriptionPlan plan = new SubscriptionPlan("Synthetic plan", 3, new BigDecimal("12.34"));
        plan.setPlanFeatures("{\"features\":[\"history\"],\"enabled\":true}");
        add(rows, plan);
        User user = new User("Synthetic user", "test-" + UUID.randomUUID() + "@example.invalid",
                "synthetic-test-hash", UserRole.TECHNICIAN, "ACTIVE");
        user.setUserPhone("+380000000000");
        add(rows, user);
        BuildingSubscription subscription = new BuildingSubscription(
                LocalDate.of(2026, 1, 1), "ACTIVE", building, plan);
        subscription.setSubscriptionEndDate(LocalDate.of(2027, 1, 1));
        add(rows, subscription);
        add(rows, new UserBuildingAccess(user, building));
        Zone zone = new Zone("Synthetic zone", building);
        zone.setZoneDescription("Синтетична зона");
        add(rows, zone);
        add(rows, new DetectionRule("humidity", ">", new BigDecimal("75.125"), zone));
        Device device = new Device("test-" + UUID.randomUUID(), "ACTIVE", zone);
        device.setLastSeenAt(MEASURED_AT);
        add(rows, device);
        Incident incident = new Incident("NEW", "SENSOR", zone);
        incident.setIncidentConfirmedAt(MEASURED_AT.plusSeconds(1));
        incident.setIncidentClosedAt(MEASURED_AT.plusSeconds(2));
        add(rows, incident);
        IncidentStatusHistory history = new IncidentStatusHistory(MEASURED_AT, "CONFIRMED", incident);
        history.setHistoryOldStatus("NEW");
        history.setUser(user);
        add(rows, history);
        ResidentReport report = new ResidentReport("Synthetic report", "NEW", user, zone);
        report.setIncident(incident);
        report.setReportAttachments("[{\"name\":\"synthetic.jpg\"}]");
        add(rows, report);
        SensorReading reading = new SensorReading("event-" + UUID.randomUUID(), MEASURED_AT, device);
        reading.setLeakSignal(false);
        reading.setHumidity(new BigDecimal("65.12"));
        reading.setWaterLevel(new BigDecimal("12.345"));
        reading.setFlowRate(new BigDecimal("1.234"));
        add(rows, reading);
        WorkOrder work = new WorkOrder("NEW", MEASURED_AT, incident, user);
        work.setWorkStartedAt(MEASURED_AT.plusSeconds(3));
        work.setWorkDueAt(MEASURED_AT.plusSeconds(4));
        add(rows, work);
        RepairRecord repair = new RepairRecord("Synthetic repair", MEASURED_AT, work);
        repair.setRepairVerificationResult("VERIFIED");
        repair.setRepairVerifiedBy(UUID.randomUUID());
        repair.setRepairVerifiedAt(MEASURED_AT.plusSeconds(5));
        repair.setUser(user);
        add(rows, repair);
        add(rows, new DetectionEvidence(incident,reading,"HUMIDITY GT 60; observed=65.12"));
        return rows;
    }

    private <T> T add(List<Object> rows, T record) {
        T persisted = save(record);
        rows.add(persisted);
        return persisted;
    }

    private <T> T save(T record) {
        return this.<T>repository(record.getClass()).save(record);
    }

    @SuppressWarnings("unchecked")
    private <T> JpaRepository<T, UUID> repository(Class<?> entityType) {
        return (JpaRepository<T, UUID>) new Repositories(context).getRepositoryFor(entityType).orElseThrow();
    }

    private UUID identifier(Object record) {
        return (UUID) entityManager.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(record);
    }

    private Map<String, Object> snapshot(Object record) throws IllegalAccessException {
        Map<String, Object> values = new LinkedHashMap<>();
        for (Field field : record.getClass().getDeclaredFields()) {
            field.setAccessible(true);
            Object value = field.get(record);
            if (value != null && field.isAnnotationPresent(JoinColumn.class)) {
                value = identifier(value);
            } else if (value != null && field.isAnnotationPresent(JdbcTypeCode.class)
                    && field.getAnnotation(JdbcTypeCode.class).value() == SqlTypes.JSON) {
                value = JsonMapper.builder().build().readTree((String) value);
            }
            values.put(field.getName(), value);
        }
        return values;
    }

    private static <T> T record(List<Object> records, Class<T> type) {
        return records.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    private static void assertSqlState(String expected, org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatThrownBy(action).satisfies(error -> {
            Throwable current = error;
            while (current != null && !(current instanceof SQLException)) {
                current = current.getCause();
            }
            assertThat(current).as("PostgreSQL constraint exception").isInstanceOf(SQLException.class);
            assertThat(((SQLException) current).getSQLState()).isEqualTo(expected);
        });
    }
}