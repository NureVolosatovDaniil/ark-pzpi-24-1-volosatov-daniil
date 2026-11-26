package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateZoneRequest(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 4000) String description) {
}