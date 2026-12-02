package ua.nure.leaktrack.dto;

import java.time.LocalDate;
import java.util.UUID;

public record BuildingSubscriptionResponse(
        UUID id,
        UUID buildingId,
        UUID planId,
        LocalDate startDate,
        LocalDate endDate,
        String status,
        boolean effectiveActive) {
}