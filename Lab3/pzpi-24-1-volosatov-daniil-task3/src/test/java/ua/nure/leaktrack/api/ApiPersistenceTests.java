package ua.nure.leaktrack.api;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.nure.leaktrack.persistence.DedicatedPostgresTestDatabase;
import ua.nure.leaktrack.persistence.entity.*;
import ua.nure.leaktrack.persistence.repository.*;
import ua.nure.leaktrack.service.AccountService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "LEAKTRACK_LAB3_API_TESTS", matches = "(?i)true")
@SpringBootTest(properties = {"leaktrack.bootstrap-admin.enabled=false", "leaktrack.time-zone=UTC"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers = DedicatedPostgresTestDatabase.class)
@Transactional
class ApiPersistenceTests {
    private static final String PASSWORD = "Synthetic-only-password";
    @Autowired private MockMvc mvc;
    @Autowired private EntityManager em;
    @Autowired private PasswordEncoder passwords;
    @Autowired private UserRepository users;
    @Autowired private UserBuildingAccessRepository grants;
    @Autowired private RepairRecordRepository repairs;
    @Autowired private IncidentRepository incidents;
    @Autowired private WorkOrderRepository workOrders;
    @Autowired private AccountService accounts;
    private final JsonMapper json = JsonMapper.builder().build();
    private User admin;
    private User dispatcher;
    private User resident;
    private User anotherResident;
    private User technician;
    private User anotherTechnician;
    private Building building;
    private Building otherBuilding;
    private Zone zone;
    private Zone otherZone;

    @BeforeEach
    void fixture() {
        building = persist(new Building("Synthetic building", "Synthetic address"));
        otherBuilding = persist(new Building("Other synthetic building", "Synthetic address"));
        zone = persist(new Zone("Synthetic zone", building));
        otherZone = persist(new Zone("Other synthetic zone", otherBuilding));
        String hash = passwords.encode(PASSWORD);
        admin = account(UserRole.ADMINISTRATOR, hash);
        dispatcher = account(UserRole.DISPATCHER, hash);
        resident = account(UserRole.RESIDENT, hash);
        anotherResident = account(UserRole.RESIDENT, hash);
        technician = account(UserRole.TECHNICIAN, hash);
        anotherTechnician = account(UserRole.TECHNICIAN, hash);
        for (User user : new User[]{dispatcher, resident, anotherResident, technician, anotherTechnician})
            persist(new UserBuildingAccess(user, building));
        em.flush();
    }

    @Test
    void residentReportCanCompleteTwoSeparateRepairAttemptsAfterFailedVerification() throws Exception {
        runRepairScenario();
    }

    @Test
    void expiredSubscriptionDoesNotBlockExistingRepairWorkflow() throws Exception {
        SubscriptionPlan plan = persist(new SubscriptionPlan("Synthetic fixture", 1, new BigDecimal("1.00")));
        BuildingSubscription subscription = new BuildingSubscription(LocalDate.now(ZoneOffset.UTC).minusYears(1),
                "ACTIVE", building, plan);
        subscription.setSubscriptionEndDate(LocalDate.now(ZoneOffset.UTC).minusDays(1));
        persist(subscription); em.flush();
        call(admin, HttpMethod.POST, "/zones", "{\"buildingId\":\"" + building.getBuildingId()
                + "\",\"name\":\"Blocked\"}", 409);
        runRepairScenario();
    }

    private void runRepairScenario() throws Exception {
        JsonNode report = call(resident, HttpMethod.POST, "/resident-reports",
                "{\"zoneId\":\"" + zone.getZoneId() + "\",\"description\":\"Synthetic leak\"}", 201);
        call(anotherResident, HttpMethod.GET, "/resident-reports/" + report.get("id").asText(), null, 404);
        JsonNode linked = call(dispatcher, HttpMethod.POST, "/resident-reports/" + report.get("id").asText() + "/review", "{}", 200);
        String incidentId = linked.get("incidentId").asText();
        JsonNode repeatedReview = call(dispatcher, HttpMethod.POST,
                "/resident-reports/" + report.get("id").asText() + "/review", "{}", 409);
        assertThat(repeatedReview.get("code").asText()).isEqualTo("REPORT_ALREADY_REVIEWED");
        assertThat(call(dispatcher, HttpMethod.GET, "/resident-reports/" + report.get("id").asText(), null, 200)
                .get("incidentId").asText()).isEqualTo(incidentId);
        assertThat(incidents.count(ua.nure.leaktrack.service.QueryFilters.eq("zone.zoneId", zone.getZoneId())))
                .isEqualTo(1);
        call(dispatcher, HttpMethod.POST, "/incidents/" + incidentId + "/confirmation", null, 200);
        JsonNode work = call(dispatcher, HttpMethod.POST, "/work-orders",
                "{\"incidentId\":\"" + incidentId + "\",\"technicianId\":\"" + technician.getUserId() + "\"}", 201);
        String workId = work.get("id").asText();
        call(anotherTechnician, HttpMethod.PATCH, "/work-orders/" + workId + "/status", "{\"status\":\"IN_PROGRESS\"}", 404);
        call(technician, HttpMethod.PATCH, "/work-orders/" + workId + "/status", "{\"status\":\"IN_PROGRESS\"}", 200);
        JsonNode first = call(technician, HttpMethod.POST, "/repair-records",
                "{\"workOrderId\":\"" + workId + "\",\"description\":\"First synthetic attempt\"}", 201);
        String firstId = first.get("id").asText();
        call(technician, HttpMethod.POST, "/repair-records/" + firstId + "/verification", "{\"approved\":true}", 403);
        call(dispatcher, HttpMethod.POST, "/repair-records/" + firstId + "/verification", "{\"approved\":false}", 200);
        call(dispatcher, HttpMethod.POST, "/repair-records/" + firstId + "/verification", "{\"approved\":true}", 409);
        JsonNode second = call(technician, HttpMethod.POST, "/repair-records",
                "{\"workOrderId\":\"" + workId + "\",\"description\":\"Second synthetic attempt\"}", 201);
        assertThat(second.get("id").asText()).isNotEqualTo(firstId);
        call(dispatcher, HttpMethod.POST, "/repair-records/" + second.get("id").asText() + "/verification", "{\"approved\":true}", 200);
        JsonNode history = call(dispatcher, HttpMethod.GET, "/incidents/" + incidentId + "/status-history", null, 200);
        assertThat(history.get("totalElements").asInt()).isEqualTo(7);
        em.flush(); em.clear();
        assertThat(repairs.findById(UUID.fromString(firstId)).orElseThrow().getRepairVerificationResult()).isEqualTo("FAILED");
        assertThat(repairs.findById(UUID.fromString(second.get("id").asText())).orElseThrow().getRepairVerificationResult())
                .isEqualTo("APPROVED");
        assertThat(incidents.findById(UUID.fromString(incidentId)).orElseThrow().getIncidentStatus()).isEqualTo("CLOSED");
        assertThat(call(technician, HttpMethod.GET, "/repair-records?workOrderId=" + workId, null, 200)
                .get("totalElements").asInt()).isEqualTo(2);
    }

    @Test
    void readingRetriesAreIdempotentAndConflictingPayloadsAreRejected() throws Exception {
        String deviceId = call(admin, HttpMethod.POST, "/devices", "{\"zoneId\":\"" + zone.getZoneId()
                + "\",\"identifier\":\"synthetic-" + UUID.randomUUID() + "\"}", 201).get("id").asText();
        String payload = "{\"eventIdentifier\":\"synthetic-event\",\"measuredAt\":\"2020-01-01T00:00:00Z\",\"humidity\":40.25}";
        String readingId = call(admin, HttpMethod.POST, "/devices/" + deviceId + "/readings", payload, 201).get("id").asText();
        assertThat(call(admin, HttpMethod.POST, "/devices/" + deviceId + "/readings", payload, 200).get("id").asText())
                .isEqualTo(readingId);
        call(admin, HttpMethod.POST, "/devices/" + deviceId + "/readings", payload.replace("40.25", "41.25"), 409);
        call(resident, HttpMethod.GET, "/sensor-readings/" + readingId, null, 403);
        call(dispatcher, HttpMethod.GET, "/devices/" + deviceId + "/readings", null, 200);
        call(admin, HttpMethod.PUT, "/devices/" + deviceId, "{\"status\":\"INACTIVE\"}", 200);
        call(admin, HttpMethod.POST, "/devices/" + deviceId + "/readings", payload.replace("synthetic-event", "another-event"), 409);
    }

    @Test
    void configurationAndSubscriptionOperationsPreserveStoredStatusAndCapacity() throws Exception {
        UUID planId = persist(new SubscriptionPlan("Synthetic fixture", 2, new BigDecimal("1.00"))).getPlanId();
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        JsonNode subscription = call(admin, HttpMethod.POST, "/building-subscriptions",
                "{\"buildingId\":\"" + building.getBuildingId() + "\",\"planId\":\"" + planId
                        + "\",\"startDate\":\"" + today + "\",\"status\":\"ACTIVE\"}", 201);
        assertThat(subscription.get("effectiveActive").asBoolean()).isTrue();
        String secondZone = call(admin, HttpMethod.POST, "/zones", "{\"buildingId\":\"" + building.getBuildingId()
                + "\",\"name\":\"Second synthetic zone\"}", 201).get("id").asText();
        call(admin, HttpMethod.POST, "/zones", "{\"buildingId\":\"" + building.getBuildingId()
                + "\",\"name\":\"Over capacity\"}", 409);
        call(admin, HttpMethod.PUT, "/zones/" + secondZone, "{\"name\":\"Updated zone\",\"description\":\"Synthetic\"}", 200);
        call(admin, HttpMethod.POST, "/building-subscriptions", "{\"buildingId\":\"" + building.getBuildingId()
                + "\",\"planId\":\"" + planId + "\",\"startDate\":\"" + today + "\",\"status\":\"ACTIVE\"}", 409);
        JsonNode expired = call(admin, HttpMethod.PUT, "/building-subscriptions/" + subscription.get("id").asText(),
                "{\"planId\":\"" + planId + "\",\"startDate\":\"2020-01-01\",\"endDate\":\"2020-01-02\",\"status\":\"ACTIVE\"}", 200);
        assertThat(expired.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(expired.get("effectiveActive").asBoolean()).isFalse();
    }

    @Test
    void buildingBoundariesAndRevokedMembershipApplyToReadsAndWrites() throws Exception {
        call(dispatcher, HttpMethod.POST, "/incidents", "{\"zoneId\":\"" + otherZone.getZoneId() + "\"}", 404);
        call(dispatcher, HttpMethod.GET, "/buildings/" + otherBuilding.getBuildingId(), null, 404);
        var list = call(dispatcher, HttpMethod.GET, "/zones?buildingId=" + otherBuilding.getBuildingId(), null, 200);
        assertThat(list.get("totalElements").asInt()).isZero();
        call(admin, HttpMethod.DELETE, "/users/" + resident.getUserId() + "/building-access/" + building.getBuildingId(), null, 204);
        call(resident, HttpMethod.POST, "/resident-reports", "{\"zoneId\":\"" + zone.getZoneId() + "\",\"description\":\"Synthetic\"}", 404);
        call(admin, HttpMethod.PUT, "/users/" + resident.getUserId() + "/building-access/" + building.getBuildingId(), null, 204);
        call(admin, HttpMethod.PUT, "/users/" + resident.getUserId() + "/building-access/" + building.getBuildingId(), null, 204);
        assertThat(grants.findAll().stream().filter(grant -> grant.getUser().getUserId().equals(resident.getUserId())
                && grant.getBuilding().getBuildingId().equals(building.getBuildingId())).count()).isEqualTo(1);
    }

    @Test
    void userCreationHashesPasswordAndDuplicateEmailIsAConflict() throws Exception {
        String email = "synthetic-" + UUID.randomUUID() + "@example.invalid";
        String payload = "{\"fullName\":\"Synthetic\",\"email\":\"" + email
                + "\",\"password\":\"" + PASSWORD + "\",\"role\":\"RESIDENT\"}";
        JsonNode result = call(admin, HttpMethod.POST, "/users", payload, 201);
        assertThat(result.has("password")).isFalse();
        User created = users.findById(UUID.fromString(result.get("id").asText())).orElseThrow();
        assertThat(created.getUserPasswordHash()).isNotEqualTo(PASSWORD);
        assertThat(passwords.matches(PASSWORD, created.getUserPasswordHash())).isTrue();
        call(admin, HttpMethod.POST, "/users", payload, 409);
        call(admin, HttpMethod.PATCH, "/users/" + created.getUserId(),
                "{\"fullName\":\"Synthetic\",\"status\":\"DISABLED\"}", 200);
        call(created, HttpMethod.GET, "/auth/me", null, 401);
    }

    @Test
    void loginSessionCanRetrieveScopedResourcesAndBeInvalidated() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/api/v1/auth/login").session(session).with(csrf()).contentType("application/json")
                .content("{\"email\":\"" + resident.getUserEmail() + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/buildings").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(post("/api/v1/auth/logout").session(session).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void sensorIncidentsCannotBeClosedWithoutApprovedVerificationRules() throws Exception {
        Incident incident = persist(new Incident("AWAITING_VERIFICATION", "SENSOR", zone));
        WorkOrder work = persist(new WorkOrder("COMPLETED", Instant.now(), incident, technician));
        RepairRecord repair = persist(new RepairRecord("Synthetic", Instant.now(), work));
        repair.setUser(technician); em.flush();
        call(dispatcher, HttpMethod.POST, "/repair-records/" + repair.getRepairId() + "/verification", "{\"approved\":true}", 409);
        assertThat(repair.getRepairVerificationResult()).isNull();
        assertThat(incident.getIncidentStatus()).isEqualTo("AWAITING_VERIFICATION");
    }

    @Test
    void detectionRuleConfigurationIsValidatedAndDoesNotCreateIncidents() throws Exception {
        long before = incidents.count();
        JsonNode rule = call(admin, HttpMethod.POST, "/detection-rules", "{\"zoneId\":\"" + zone.getZoneId()
                + "\",\"parameter\":\"HUMIDITY\",\"operator\":\"GT\",\"threshold\":75,\"enabled\":true}", 201);
        call(dispatcher, HttpMethod.GET, "/detection-rules/" + rule.get("id").asText(), null, 200);
        call(admin, HttpMethod.PUT, "/detection-rules/" + rule.get("id").asText(),
                "{\"parameter\":\"LEAK_SIGNAL\",\"operator\":\"GT\",\"threshold\":1,\"enabled\":true}", 400);
        call(admin, HttpMethod.PUT, "/detection-rules/" + rule.get("id").asText(),
                "{\"parameter\":\"LEAK_SIGNAL\",\"operator\":\"EQ\",\"threshold\":1,\"enabled\":true}", 200);
        assertThat(incidents.count()).isEqualTo(before);
    }

    @Test
    void bootstrapDoesNotOverwriteAnExistingAdministrator() {
        long before = users.count();
        String hash = admin.getUserPasswordHash();
        accounts.bootstrap("another@example.invalid", "Another-synthetic-password");
        assertThat(users.count()).isEqualTo(before);
        assertThat(admin.getUserPasswordHash()).isEqualTo(hash);
    }

    @Test
    void qualifyingEventsCreateOneIncidentAndRetainEvidenceWithoutDuplicatingRetries() throws Exception {
        Device device=persist(new Device("synthetic-"+UUID.randomUUID(),"ACTIVE",zone));
        persist(new DetectionRule("LEAK_SIGNAL","EQ",BigDecimal.ONE,zone));em.flush();
        UUID deviceId=device.getDeviceId();
        String body="{\"eventIdentifier\":\"event-one\",\"measuredAt\":\""+Instant.now().minusSeconds(1)+"\",\"leakSignal\":true}";
        call(admin,HttpMethod.POST,"/devices/"+deviceId+"/readings",body,201);
        call(admin,HttpMethod.POST,"/devices/"+deviceId+"/readings",body,200);
        String second="{\"eventIdentifier\":\"event-two\",\"measuredAt\":\""+Instant.now().minusSeconds(1)+"\",\"leakSignal\":true}";
        call(admin,HttpMethod.POST,"/devices/"+deviceId+"/readings",second,201);
        var found=call(dispatcher,HttpMethod.GET,"/incidents?zoneId="+zone.getZoneId(),null,200).get("items");
        assertThat(found.size()).isEqualTo(1);assertThat(found.get(0).get("source").asText()).isEqualTo("SENSOR");
        var evidence=call(dispatcher,HttpMethod.GET,"/incidents/"+found.get(0).get("id").asText()+"/detection-evidence",null,200);
        assertThat(evidence.get("totalElements").asLong()).isEqualTo(2);
    }

    @Test
    void deviceKeysAreIndependentOfSessionsAndDeactivationRejectsSubmissions() throws Exception {
        Device device=persist(new Device("synthetic-"+UUID.randomUUID(),"ACTIVE",zone));em.flush();UUID id=device.getDeviceId();
        String secret="Synthetic-device-secret-with-at-least-32-characters";
        call(admin,HttpMethod.PUT,"/devices/"+id+"/credential","{\"secret\":\""+secret+"\"}",204);
        String body="{\"eventIdentifier\":\"device-event\",\"measuredAt\":\""+Instant.now().minusSeconds(1)+"\",\"leakSignal\":false}";
        mvc.perform(post("/api/v1/iot/devices/"+id+"/readings").header("X-Device-Key",secret)
                .contentType("application/json").content(body)).andExpect(status().isCreated());em.flush();em.clear();
        assertThat(em.find(Device.class,id).getCredentialHash()).isNotEqualTo(secret);
        call(admin,HttpMethod.PUT,"/devices/"+id,"{\"status\":\"INACTIVE\"}",200);
        mvc.perform(post("/api/v1/iot/devices/"+id+"/readings").header("X-Device-Key",secret)
                .contentType("application/json").content(body)).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectionPersistsReasonAndHistoryAndCannotBeConfirmed() throws Exception {
        var incident=call(dispatcher,HttpMethod.POST,"/incidents","{\"zoneId\":\""+zone.getZoneId()+"\"}",201);
        String id=incident.get("id").asText();
        var rejected=call(dispatcher,HttpMethod.POST,"/incidents/"+id+"/rejection","{\"reason\":\"Inspection found no leak\"}",200);
        assertThat(rejected.get("status").asText()).isEqualTo("REJECTED");
        assertThat(rejected.get("rejectionReason").asText()).isEqualTo("Inspection found no leak");
        call(dispatcher,HttpMethod.POST,"/incidents/"+id+"/confirmation",null,409);
        var history=call(dispatcher,HttpMethod.GET,"/incidents/"+id+"/status-history",null,200);
        assertThat(history.get("totalElements").asLong()).isEqualTo(2);
    }

    @Test
    void freshNormalReadingAllowsDispatcherClosureButDoesNotCloseIncidentItself() throws Exception {
        Incident incident=persist(new Incident("AWAITING_VERIFICATION","SENSOR",zone));
        Device device=persist(new Device("synthetic-"+UUID.randomUUID(),"ACTIVE",zone));
        persist(new DetectionRule("LEAK_SIGNAL","EQ",BigDecimal.ONE,zone));
        WorkOrder work=persist(new WorkOrder("COMPLETED",Instant.now().minusSeconds(120),incident,technician));
        RepairRecord repair=persist(new RepairRecord("Synthetic repair",Instant.now().minusSeconds(60),work));repair.setUser(technician);em.flush();
        UUID id=incident.getIncidentId();UUID repairId=repair.getRepairId();UUID deviceId=device.getDeviceId();
        call(dispatcher,HttpMethod.POST,"/repair-records/"+repairId+"/verification","{\"approved\":true}",409);
        call(admin,HttpMethod.POST,"/devices/"+deviceId+"/readings","{\"eventIdentifier\":\"normal\",\"measuredAt\":\""+Instant.now().minusSeconds(1)+"\",\"leakSignal\":false}",201);
        assertThat(call(dispatcher,HttpMethod.GET,"/incidents/"+id,null,200).get("status").asText()).isEqualTo("AWAITING_VERIFICATION");
        call(dispatcher,HttpMethod.POST,"/repair-records/"+repairId+"/verification","{\"approved\":true}",200);
        assertThat(call(dispatcher,HttpMethod.GET,"/incidents/"+id,null,200).get("status").asText()).isEqualTo("CLOSED");
    }

    @Test
    void configurationExportImportUpdatesOnlyResourcesInTheSelectedBuilding() throws Exception {
        var exported=call(admin,HttpMethod.GET,"/administration/buildings/"+building.getBuildingId()+"/configuration",null,200);
        var changed=(tools.jackson.databind.node.ObjectNode)exported;
        changed.put("name","Imported synthetic building");
        call(admin,HttpMethod.POST,"/administration/configuration-import",json.writeValueAsString(changed),200);
        assertThat(call(admin,HttpMethod.GET,"/buildings/"+building.getBuildingId(),null,200).get("name").asText()).isEqualTo("Imported synthetic building");
        call(resident,HttpMethod.GET,"/administration/buildings/"+building.getBuildingId()+"/configuration",null,403);
    }

    private JsonNode call(User actor, HttpMethod method, String path, String body, int expectedStatus) throws Exception {
        var request = request(method, "/api/v1" + path).with(user(actor.getUserId().toString())).with(csrf());
        if (body != null) request.contentType("application/json").content(body);
        var result = mvc.perform(request).andExpect(status().is(expectedStatus)).andReturn();
        if (result.getResponse().getStatus() >= 200 && result.getResponse().getStatus() < 300) {
            // Requests share a test transaction; preserve successful changes before a later refresh reloads them.
            em.flush();
            em.clear();
        }
        return result.getResponse().getContentAsString().isEmpty() ? json.nullNode()
                : json.readTree(result.getResponse().getContentAsString());
    }

    private User account(UserRole role, String hash) {
        return persist(new User("Synthetic " + role, "synthetic-" + UUID.randomUUID() + "@example.invalid", hash, role, "ACTIVE"));
    }

    private <T> T persist(T value) { em.persist(value); return value; }
}