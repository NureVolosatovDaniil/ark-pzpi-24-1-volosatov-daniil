package ua.nure.leaktrack.dto;

import java.util.UUID;

public record BuildingAccessResponse(UUID id, UUID userId, UUID buildingId) {
}