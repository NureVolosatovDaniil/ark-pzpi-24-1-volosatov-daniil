package ua.nure.leaktrack.dto;

import java.math.BigDecimal;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public record SubscriptionPlanResponse(
        UUID id,
        String name,
        Integer zoneLimit,
        JsonNode features,
        BigDecimal price) {
}