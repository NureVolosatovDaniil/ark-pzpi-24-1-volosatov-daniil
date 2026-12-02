package ua.nure.leaktrack;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import ua.nure.leaktrack.persistence.entity.*;
import ua.nure.leaktrack.persistence.repository.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SuppressWarnings("unchecked")
class ApiSecurityTests extends ApiTestSupport {
    private static final String PASSWORD = "Synthetic-only-password";
    private static final String HASH = new BCryptPasswordEncoder(4).encode(PASSWORD);
    private final UUID adminId = UUID.randomUUID();
    private final UUID residentId = UUID.randomUUID();
    @Autowired private MockMvc mvc;
    @Autowired private UserRepository users;
    @Autowired private BuildingRepository buildings;
    @Autowired private ZoneRepository zones;
    @Autowired private UserBuildingAccessRepository grants;
    @Autowired private ResidentReportRepository reports;
    @MockitoBean private JdbcTemplate jdbcTemplate;
    private User admin;
    private User resident;

    @BeforeEach
    void accounts() {
        admin = account(adminId, UserRole.ADMINISTRATOR);
        resident = account(residentId, UserRole.RESIDENT);
        when(users.findById(adminId)).thenReturn(Optional.of(admin));
        when(users.findById(residentId)).thenReturn(Optional.of(resident));
        when(users.findByUserEmail(admin.getUserEmail())).thenReturn(Optional.of(admin));
        when(buildings.findAll()).thenReturn(List.of());
        when(grants.findAll(any(Specification.class))).thenReturn(List.of());
    }

    @Test
    void csrfEndpointProvidesTokenAndSession() throws Exception {
        var result = mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty()).andExpect(jsonPath("$.headerName").value("X-CSRF-TOKEN"))
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNotNull();
    }

    @Test
    void loginRotatesSessionAndLogoutRemovesAuthentication() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String originalId = session.getId();
        mvc.perform(post("/api/v1/auth/login").session(session).with(request -> {
                    request.setRequestedSessionId(originalId); request.setRequestedSessionIdValid(true); return request;
                }).with(csrf()).contentType("application/json")
                .content("{\"email\":\"" + admin.getUserEmail() + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMINISTRATOR"))
                .andExpect(jsonPath("$.password").doesNotExist()).andExpect(jsonPath("$.passwordHash").doesNotExist());
        assertThat(session.getId()).isNotEqualTo(originalId);
        mvc.perform(get("/api/v1/auth/me").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(adminId.toString()));
        mvc.perform(post("/api/v1/auth/logout").session(session).with(csrf())).andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidLoginHasGenericProblemWithoutCredentials() throws Exception {
        mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType("application/json")
                .content("{\"email\":\"missing@example.invalid\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized()).andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"))
                .andExpect(content().string(not(containsString(PASSWORD))));
    }

    @Test
    void missingAuthenticationAndCsrfAreRejected() throws Exception {
        mvc.perform(get("/api/v1/buildings")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                .content("{\"email\":\"x@example.invalid\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void disabledAccountCannotUseExistingAuthentication() throws Exception {
        admin.setUserStatus("DISABLED");
        mvc.perform(get("/api/v1/auth/me").with(user(adminId.toString())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void administratorIsNotImplicitlyDispatcher() throws Exception {
        mvc.perform(post("/api/v1/incidents").with(user(adminId.toString())).with(csrf())
                .contentType("application/json").content("{\"zoneId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidRequestHasFieldErrorsWithoutEchoingInput() throws Exception {
        mvc.perform(post("/api/v1/users").with(user(adminId.toString())).with(csrf()).contentType("application/json")
                .content("{\"fullName\":\" \",\"email\":\"invalid\",\"password\":\"short\",\"role\":\"RESIDENT\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors").isNotEmpty())
                .andExpect(content().string(not(containsString("short"))));
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void unknownFieldsAndInvalidIdentifiersAreRejected() throws Exception {
        mvc.perform(post("/api/v1/buildings").with(user(adminId.toString())).with(csrf())
                .contentType("application/json").content("{\"name\":\"Synthetic\",\"address\":\"Synthetic\",\"ownerId\":\"forged\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/buildings/not-a-uuid").with(user(adminId.toString())))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"measuredAt\":\"2020-01-01T00:00:00Z\",\"humidity\":101}",
            "{\"measuredAt\":\"2020-01-01T00:00:00Z\",\"flowRate\":-1}",
            "{\"measuredAt\":\"2020-01-01T00:00:00Z\",\"waterLevel\":1.1234}",
            "{\"measuredAt\":\"2999-01-01T00:00:00Z\",\"leakSignal\":false}"})
    void invalidReadingsAreRejected(String fields) throws Exception {
        String body = "{\"eventIdentifier\":\"synthetic\"," + fields.substring(1);
        mvc.perform(post("/api/v1/devices/" + UUID.randomUUID() + "/readings")
                .with(user(adminId.toString())).with(csrf()).contentType("application/json").content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void resourceOutsideBuildingScopeIsHidden() throws Exception {
        UUID buildingId = UUID.randomUUID();
        Building building = new Building("Synthetic", "Synthetic");
        ReflectionTestUtils.setField(building, "buildingId", buildingId);
        when(buildings.findById(buildingId)).thenReturn(Optional.of(building));
        mvc.perform(get("/api/v1/buildings/" + buildingId).with(user(residentId.toString())))
                .andExpect(status().isNotFound());
    }

    @Test
    void residentCannotReadAnotherResidentsReportEvenInSameBuilding() throws Exception {
        UUID buildingId = UUID.randomUUID();
        Building building = new Building("Synthetic", "Synthetic");
        ReflectionTestUtils.setField(building, "buildingId", buildingId);
        UserBuildingAccess grant = new UserBuildingAccess(resident, building);
        when(grants.findAll(any(Specification.class))).thenReturn(List.of(grant));
        Zone zone = new Zone("Synthetic", building);
        ResidentReport report = new ResidentReport("Synthetic", "NEW", admin, zone);
        UUID reportId = UUID.randomUUID();
        when(reports.findById(reportId)).thenReturn(Optional.of(report));
        mvc.perform(get("/api/v1/resident-reports/" + reportId).with(user(residentId.toString())))
                .andExpect(status().isNotFound());
    }

    @Test
    void administratorReceivesPaginatedDtoWithoutEntityInternals() throws Exception {
        Building building = new Building("Synthetic", "Synthetic");
        ReflectionTestUtils.setField(building, "buildingId", UUID.randomUUID());
        when(buildings.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(building)));
        mvc.perform(get("/api/v1/buildings").with(user(adminId.toString()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("Synthetic"))
                .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.page").value(0));
    }

    @Test
    void paginationIsBoundedAndErrorsCanBeLocalized() throws Exception {
        mvc.perform(get("/api/v1/buildings?size=101").with(user(adminId.toString())).header("Accept-Language", "uk"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PAGINATION"))
                .andExpect(jsonPath("$.detail").value("Перевірте поля запиту."));
    }


    @Test
    void realCsrfTokenCanBeUsedForLoginAndRefreshedForLogout() throws Exception {
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        var initial = mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) initial.getRequest().getSession(false);
        var token = json.readTree(initial.getResponse().getContentAsString());
        mvc.perform(post("/api/v1/auth/login").session(session)
                .header(token.get("headerName").asText(), token.get("token").asText())
                .contentType("application/json").content("{\"email\":\"" + admin.getUserEmail()
                        + "\",\"password\":\"" + PASSWORD + "\"}")).andExpect(status().isOk());
        var refreshed = mvc.perform(get("/api/v1/auth/csrf").session(session))
                .andExpect(status().isOk()).andReturn();
        var next = json.readTree(refreshed.getResponse().getContentAsString());
        mvc.perform(post("/api/v1/auth/logout").session(session)
                .header(next.get("headerName").asText(), next.get("token").asText()))
                .andExpect(status().isNoContent());
    }

    @Test
    void databaseLookupFailureHasSanitizedProblemResponse() throws Exception {
        when(users.findById(adminId)).thenThrow(
                new org.springframework.dao.DataAccessResourceFailureException("private connection details"));
        mvc.perform(get("/api/v1/auth/me").with(user(adminId.toString())))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("DATABASE_UNAVAILABLE"))
                .andExpect(content().string(not(containsString("private connection details"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/health", "/api/v1/auth/me"})
    void unsupportedResponseMediaTypeIsNotAnInternalServerError(String path) throws Exception {
        mvc.perform(get(path).with(user(adminId.toString())).accept("application/xml"))
                .andExpect(status().isNotAcceptable())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("NOT_ACCEPTABLE"));
    }

    @Test
    void databaseConstraintFailureDoesNotExposeSqlDetails() throws Exception {
        when(buildings.findAll(any(Specification.class), any(Pageable.class)))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException("private SQL details"));

        mvc.perform(get("/api/v1/buildings").with(user(adminId.toString())))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DATA_CONFLICT"))
                .andExpect(content().string(not(containsString("private SQL details"))));
    }

    @Test
    void transactionFailureDoesNotExposeInternalDetails() throws Exception {
        when(buildings.findAll(any(Specification.class), any(Pageable.class)))
                .thenThrow(new org.springframework.transaction.UnexpectedRollbackException("private transaction details"));

        mvc.perform(get("/api/v1/buildings").with(user(adminId.toString())))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("private transaction details"))));
    }

    @ParameterizedTest
    @ValueSource(strings={"/api/v1/administration/tls","/api/v1/administration/backups"})
    void residentsCannotUseAdministrativeOperations(String path) throws Exception {
        mvc.perform(get(path).with(user(residentId.toString()))).andExpect(status().isForbidden());
    }

    @Test
    void userSessionCannotReplaceDeviceCredentials() throws Exception {
        mvc.perform(post("/api/v1/iot/devices/"+UUID.randomUUID()+"/readings").with(user(adminId.toString()))
                .contentType("application/json").content("{\"eventIdentifier\":\"synthetic\",\"measuredAt\":\"2020-01-01T00:00:00Z\",\"leakSignal\":false}"))
                .andExpect(status().isUnauthorized());
    }

    private User account(UUID id, UserRole role) {
        User user = new User("Synthetic", id + "@example.invalid", HASH, role, "ACTIVE");
        ReflectionTestUtils.setField(user, "userId", id);
        ReflectionTestUtils.setField(user, "userCreatedAt", Instant.parse("2020-01-01T00:00:00Z"));
        return user;
    }
}