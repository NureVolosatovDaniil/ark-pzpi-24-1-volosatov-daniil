package ua.nure.leaktrack.dto;

import java.time.Instant;
import java.util.UUID;

public record IncidentHistoryResponse(
        UUID id,
        UUID incidentId,
        Instant changedAt,
        String oldStatus,
        String newStatus,
        UUID changedByUserId) {
}