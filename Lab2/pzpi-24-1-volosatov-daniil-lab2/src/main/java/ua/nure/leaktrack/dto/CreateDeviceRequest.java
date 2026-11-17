package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateDeviceRequest(@NotNull UUID zoneId, @NotBlank @Size(max = 100) String identifier) {
}