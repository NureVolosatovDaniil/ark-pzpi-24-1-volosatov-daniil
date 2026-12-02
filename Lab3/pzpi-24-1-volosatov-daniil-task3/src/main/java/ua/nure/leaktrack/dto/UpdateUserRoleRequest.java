package ua.nure.leaktrack.dto;
import jakarta.validation.constraints.NotNull;
import ua.nure.leaktrack.persistence.entity.UserRole;
public record UpdateUserRoleRequest(@NotNull UserRole role) { }
