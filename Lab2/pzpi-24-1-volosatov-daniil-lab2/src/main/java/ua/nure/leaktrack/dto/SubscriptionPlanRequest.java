package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import tools.jackson.databind.JsonNode;
import ua.nure.leaktrack.service.DomainValues.PlanName;

public record SubscriptionPlanRequest(
        @NotNull PlanName name,
        @NotNull @Positive Integer zoneLimit,
        JsonNode features,
        @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal price) {
}