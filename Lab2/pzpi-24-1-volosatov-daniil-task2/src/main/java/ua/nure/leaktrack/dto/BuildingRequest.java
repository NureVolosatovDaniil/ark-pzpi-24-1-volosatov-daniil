package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BuildingRequest(
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Size(max = 255) String address) {
}