package ua.nure.leaktrack.dto;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public record ResidentReportResponse(
        UUID id,
        UUID userId,
        UUID zoneId,
        String description,
        JsonNode attachments,
        String status,
        Instant createdAt,
        UUID incidentId,
        String incidentStatus) {
}