package ua.nure.leaktrack.dto;

import java.time.Instant;
import java.util.UUID;
import ua.nure.leaktrack.persistence.entity.UserRole;

public record UserResponse(
        UUID id,
        String fullName,
        String email,
        String phone,
        UserRole role,
        String status,
        Instant createdAt) {
}