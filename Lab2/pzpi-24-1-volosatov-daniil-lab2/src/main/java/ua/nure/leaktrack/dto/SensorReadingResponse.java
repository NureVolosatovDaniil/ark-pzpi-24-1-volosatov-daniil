package ua.nure.leaktrack.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SensorReadingResponse(
        UUID id,
        UUID deviceId,
        String eventIdentifier,
        Instant measuredAt,
        Boolean leakSignal,
        BigDecimal humidity,
        BigDecimal waterLevel,
        BigDecimal flowRate) {
}