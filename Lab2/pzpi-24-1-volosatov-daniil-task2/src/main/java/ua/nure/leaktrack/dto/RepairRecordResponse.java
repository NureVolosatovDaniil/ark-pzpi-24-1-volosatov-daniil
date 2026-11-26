package ua.nure.leaktrack.dto;

import java.time.Instant;
import java.util.UUID;

public record RepairRecordResponse(
        UUID id,
        UUID workOrderId,
        UUID userId,
        String description,
        Instant completedAt,
        String verificationResult,
        UUID verifiedBy,
        Instant verifiedAt) {
}