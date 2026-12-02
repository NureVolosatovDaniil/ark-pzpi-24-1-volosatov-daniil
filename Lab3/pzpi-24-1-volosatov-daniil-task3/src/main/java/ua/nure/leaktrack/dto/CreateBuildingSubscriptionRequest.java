package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;
import ua.nure.leaktrack.service.DomainValues.SubscriptionStatus;

public record CreateBuildingSubscriptionRequest(
        @NotNull UUID buildingId,
        @NotNull UUID planId,
        @NotNull LocalDate startDate,
        LocalDate endDate,
        @NotNull SubscriptionStatus status) {
}