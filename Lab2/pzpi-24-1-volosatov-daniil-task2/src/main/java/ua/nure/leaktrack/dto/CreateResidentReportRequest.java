package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public record CreateResidentReportRequest(
        @NotNull UUID zoneId,
        @NotBlank @Size(max = 4000) String description,
        JsonNode attachments) {
}