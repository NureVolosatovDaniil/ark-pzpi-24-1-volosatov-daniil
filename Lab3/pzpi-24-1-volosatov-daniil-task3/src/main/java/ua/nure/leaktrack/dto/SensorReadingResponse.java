package ua.nure.leaktrack.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Measurement contract: humidity in percent, water level in millimetres, flow rate in litres per minute,
 * and measurement time as a UTC instant. Serialization does not convert measurement units.
 */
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