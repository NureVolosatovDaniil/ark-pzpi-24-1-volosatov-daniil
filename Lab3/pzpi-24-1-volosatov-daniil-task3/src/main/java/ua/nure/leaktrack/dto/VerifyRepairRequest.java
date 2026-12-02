package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotNull;

public record VerifyRepairRequest(@NotNull Boolean approved) {
}