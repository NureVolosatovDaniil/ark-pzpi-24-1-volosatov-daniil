package ua.nure.leaktrack.dto;

import java.time.Instant;
import java.util.UUID;

public record IncidentResponse(
        UUID id,
        UUID zoneId,
        String status,
        String source,
        Instant createdAt,
        Instant confirmedAt,
        Instant closedAt,
        String rejectionReason) {
}