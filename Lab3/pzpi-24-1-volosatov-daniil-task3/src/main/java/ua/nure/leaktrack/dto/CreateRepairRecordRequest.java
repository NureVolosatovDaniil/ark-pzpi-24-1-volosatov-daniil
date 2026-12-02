package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateRepairRecordRequest(
        @NotNull UUID workOrderId,
        @NotBlank @Size(max = 4000) String description) {
}