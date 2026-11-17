package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateZoneRequest(
        @NotNull UUID buildingId,
        @NotBlank @Size(max = 100) String name,
        @Size(max = 4000) String description) {
}