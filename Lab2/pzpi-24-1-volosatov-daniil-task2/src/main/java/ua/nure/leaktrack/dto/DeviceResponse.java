package ua.nure.leaktrack.dto;

import java.time.Instant;
import java.util.UUID;

public record DeviceResponse(UUID id, UUID zoneId, String identifier, String status, Instant lastSeenAt) {
}