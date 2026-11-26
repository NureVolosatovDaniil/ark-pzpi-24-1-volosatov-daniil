package ua.nure.leaktrack.dto;

import java.util.List;
import java.util.UUID;
import ua.nure.leaktrack.persistence.entity.UserRole;

public record CurrentUserResponse(
        UUID id,
        String fullName,
        String email,
        UserRole role,
        List<UUID> buildingIds) {
}