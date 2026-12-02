package ua.nure.leaktrack.dto;

import java.util.UUID;

public record ZoneResponse(UUID id, UUID buildingId, String name, String description) {
}