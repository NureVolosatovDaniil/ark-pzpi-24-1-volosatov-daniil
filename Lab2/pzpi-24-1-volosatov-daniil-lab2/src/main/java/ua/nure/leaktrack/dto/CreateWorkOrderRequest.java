package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

public record CreateWorkOrderRequest(@NotNull UUID incidentId, @NotNull UUID technicianId, Instant dueAt) {
}