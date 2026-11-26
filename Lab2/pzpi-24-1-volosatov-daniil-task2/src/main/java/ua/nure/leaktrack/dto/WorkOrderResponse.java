package ua.nure.leaktrack.dto;

import java.time.Instant;
import java.util.UUID;

public record WorkOrderResponse(
        UUID id,
        UUID incidentId,
        UUID technicianId,
        String status,
        Instant assignedAt,
        Instant startedAt,
        Instant dueAt) {
}