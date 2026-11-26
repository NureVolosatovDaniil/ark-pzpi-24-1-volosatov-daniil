package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record CreateIncidentRequest(@NotNull UUID zoneId) {
}