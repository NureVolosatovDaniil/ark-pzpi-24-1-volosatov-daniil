package ua.nure.leaktrack.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.Validator;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.nure.leaktrack.dto.BuildingAccessResponse;
import ua.nure.leaktrack.dto.CreateUserRequest;
import ua.nure.leaktrack.dto.CurrentUserResponse;
import ua.nure.leaktrack.dto.LoginRequest;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.UpdateUserRequest;
import ua.nure.leaktrack.dto.UserResponse;
import ua.nure.leaktrack.dto.UserSummaryResponse;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.Building;
import ua.nure.leaktrack.persistence.entity.User;
import ua.nure.leaktrack.persistence.entity.UserBuildingAccess;
import ua.nure.leaktrack.persistence.entity.UserRole;
import ua.nure.leaktrack.persistence.repository.BuildingRepository;
import ua.nure.leaktrack.persistence.repository.UserBuildingAccessRepository;
import ua.nure.leaktrack.persistence.repository.UserRepository;

import static ua.nure.leaktrack.persistence.entity.UserRole.*;
import static ua.nure.leaktrack.service.QueryFilters.*;

@Service
@Transactional(readOnly = true)
public class AccountService {
    private final UserRepository users;
    private final BuildingRepository buildings;
    private final UserBuildingAccessRepository accesses;
    private final AccessService access;
    private final ApiMapper mapper;
    private final PasswordEncoder passwords;
    private final EntityManager em;
    private final JdbcTemplate jdbc;
    private final Validator validator;
    private final String dummyHash;

    public AccountService(UserRepository users, BuildingRepository buildings, UserBuildingAccessRepository accesses,
                          AccessService access, ApiMapper mapper, PasswordEncoder passwords, EntityManager em,
                          JdbcTemplate jdbc, Validator validator) {
        this.users = users;
        this.buildings = buildings;
        this.accesses = accesses;
        this.access = access;
        this.mapper = mapper;
        this.passwords = passwords;
        this.em = em;
        this.jdbc = jdbc;
        this.validator = validator;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    public User authenticate(LoginRequest request) {
        if (request.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
            throw ApiException.unauthorized();
        User user = users.findByUserEmail(InputRules.email(request.email())).orElse(null);
        boolean matches = passwords.matches(request.password(), user == null ? dummyHash : user.getUserPasswordHash());
        if (!matches || user == null || !"ACTIVE".equals(user.getUserStatus())) throw ApiException.unauthorized();
        return user;
    }

    public CurrentUserResponse me() {
        User user = access.current();
        return new CurrentUserResponse(user.getUserId(), user.getUserFullName(), user.getUserEmail(),
                user.getUserRole(), access.buildingIds());
    }

    public PageResponse<UserResponse> list(UserRole role, String status, int page, int size) {
        access.require(ADMINISTRATOR);
        if (status != null) {
            try { DomainValues.AccountStatus.valueOf(status); }
            catch (IllegalArgumentException error) { throw ApiException.invalid("INVALID_STATUS"); }
        }
        return PageResponse.of(users.findAll(QueryFilters.<User>eq("userRole", role)
                .and(eq("userStatus", status)), page(page, size, "userFullName", "userId", false)).map(mapper::user));
    }

    public UserResponse get(UUID id) {
        access.require(ADMINISTRATOR);
        return mapper.user(users.findById(id).orElseThrow(ApiException::notFound));
    }

    @Transactional
    public UserResponse create(CreateUserRequest request) {
        access.require(ADMINISTRATOR);
        return mapper.user(insert(request));
    }

    private User insert(CreateUserRequest request) {
        if (!validator.validate(request).isEmpty()) throw ApiException.invalid("VALIDATION_FAILED");
        InputRules.password(request.password());
        String email = InputRules.email(request.email());
        if (users.findByUserEmail(email).isPresent()) throw ApiException.conflict("EMAIL_ALREADY_EXISTS");
        User user = new User(request.fullName().strip(), email, passwords.encode(request.password()), request.role(), "ACTIVE");
        user.setUserPhone(request.phone());
        return users.saveAndFlush(user);
    }

    @Transactional
    public UserResponse update(UUID id, UpdateUserRequest request) {
        access.require(ADMINISTRATOR);
        User user = em.find(User.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (user == null) throw ApiException.notFound();
        user.setUserFullName(request.fullName().strip());
        user.setUserPhone(request.phone());
        user.setUserStatus(request.status().name());
        return mapper.user(user);
    }

    @Transactional
    public UserResponse updateRole(UUID id, UserRole role) {
        access.require(ADMINISTRATOR);
        User user=em.find(User.class,id,LockModeType.PESSIMISTIC_WRITE);
        if(user==null) throw ApiException.notFound();
        user.setUserRole(role);
        return mapper.user(user);
    }

    public List<BuildingAccessResponse> grants(UUID userId) {
        access.require(ADMINISTRATOR);
        if (!users.existsById(userId)) throw ApiException.notFound();
        return accesses.findAll(eq("user.userId", userId)).stream().map(mapper::access).toList();
    }

    @Transactional
    public void grant(UUID userId, UUID buildingId, boolean allowed) {
        access.require(ADMINISTRATOR);
        User user = em.find(User.class, userId, LockModeType.PESSIMISTIC_WRITE);
        if (user == null) throw ApiException.notFound();
        Building building = buildings.findById(buildingId).orElseThrow(ApiException::notFound);
        var existing = accesses.findByUser_UserIdAndBuilding_BuildingId(userId, buildingId);
        if (allowed && existing.isEmpty()) accesses.save(new UserBuildingAccess(user, building));
        if (!allowed) existing.ifPresent(accesses::delete);
    }

    public PageResponse<UserSummaryResponse> technicians(UUID buildingId, int page, int size) {
        access.require(ADMINISTRATOR, DISPATCHER);
        access.building(buildingId);
        if (!buildings.existsById(buildingId)) throw ApiException.notFound();
        var spec = QueryFilters.<User>eq("userRole", TECHNICIAN).and(eq("userStatus", "ACTIVE"))
                .and((root, query, cb) -> {
                    var subquery = query.subquery(UUID.class);
                    var grant = subquery.from(UserBuildingAccess.class);
                    subquery.select(grant.get("accessId")).where(cb.equal(grant.get("user"), root),
                            cb.equal(grant.get("building").get("buildingId"), buildingId));
                    return cb.exists(subquery);
                });
        return PageResponse.of(users.findAll(spec, page(page, size, "userFullName", "userId", false))
                .map(user -> new UserSummaryResponse(user.getUserId(), user.getUserFullName())));
    }

    @Transactional
    public void bootstrap(String email, String password) {
        // Serialize explicit bootstrap across application instances without adding a schema object.
        jdbc.execute("SELECT pg_advisory_xact_lock(184631721)");
        if (users.exists(eq("userRole", ADMINISTRATOR))) return;
        String normalizedEmail = email == null ? "" : InputRules.email(email);
        CreateUserRequest request = new CreateUserRequest("Administrator", normalizedEmail, password, null, ADMINISTRATOR);
        var violations = validator.validate(request);
        var errors = new java.util.ArrayList<String>();
        if (violations.stream().anyMatch(violation -> "email".equals(violation.getPropertyPath().toString()))) {
            errors.add("LEAKTRACK_BOOTSTRAP_ADMIN_EMAIL must contain a valid email address of at most 255 characters");
        }
        boolean invalidPassword = violations.stream()
                .anyMatch(violation -> "password".equals(violation.getPropertyPath().toString()));
        try {
            InputRules.password(password);
        } catch (ApiException invalid) {
            invalidPassword = true;
        }
        if (invalidPassword) {
            errors.add("LEAKTRACK_BOOTSTRAP_ADMIN_PASSWORD must be nonblank, contain 12 to 72 characters, "
                    + "and fit within 72 UTF-8 bytes");
        }
        if (!errors.isEmpty()) {
            // Validation messages must identify configuration keys without including credential values.
            throw new IllegalStateException("Invalid Administrator bootstrap configuration: " + String.join("; ", errors));
        }
        insert(request);
    }
}