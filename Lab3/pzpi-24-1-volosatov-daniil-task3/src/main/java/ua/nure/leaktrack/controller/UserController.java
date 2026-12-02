package ua.nure.leaktrack.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.BuildingAccessResponse;
import ua.nure.leaktrack.dto.CreateUserRequest;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.UpdateUserRequest;
import ua.nure.leaktrack.dto.UserResponse;
import ua.nure.leaktrack.dto.UserSummaryResponse;
import ua.nure.leaktrack.persistence.entity.UserRole;
import ua.nure.leaktrack.service.AccountService;

@RestController
@RequestMapping("/api/v1")
public class UserController {
    private final AccountService accounts;
    public UserController(AccountService accounts) { this.accounts = accounts; }

    @PatchMapping("/users/{id}/role")
    public UserResponse role(@PathVariable UUID id,@Valid @RequestBody ua.nure.leaktrack.dto.UpdateUserRoleRequest request) {
        return accounts.updateRole(id,request.role());
    }
    @GetMapping("/users")
    public PageResponse<UserResponse> list(@RequestParam(required = false) UserRole role, @RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return accounts.list(role, status, page, size);
    }
    @GetMapping("/users/{id}")
    public UserResponse get(@PathVariable UUID id) { return accounts.get(id); }
    @PostMapping("/users")
    public ResponseEntity<UserResponse> create(@Valid @RequestBody CreateUserRequest request) {
        var response = accounts.create(request);
        return ResponseEntity.created(URI.create("/api/v1/users/" + response.id())).body(response);
    }
    @PatchMapping("/users/{id}")
    public UserResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateUserRequest request) {
        return accounts.update(id, request);
    }
    @GetMapping("/users/{id}/building-access")
    public List<BuildingAccessResponse> grants(@PathVariable UUID id) { return accounts.grants(id); }
    @PutMapping("/users/{userId}/building-access/{buildingId}")
    public ResponseEntity<Void> grant(@PathVariable UUID userId, @PathVariable UUID buildingId) {
        accounts.grant(userId, buildingId, true); return ResponseEntity.noContent().build();
    }
    @DeleteMapping("/users/{userId}/building-access/{buildingId}")
    public ResponseEntity<Void> revoke(@PathVariable UUID userId, @PathVariable UUID buildingId) {
        accounts.grant(userId, buildingId, false); return ResponseEntity.noContent().build();
    }
    @GetMapping("/buildings/{id}/technicians")
    public PageResponse<UserSummaryResponse> technicians(@PathVariable UUID id, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return accounts.technicians(id, page, size);
    }
}