package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Measurement contract: humidity in percent, water level in millimetres, flow rate in litres per minute,
 * and measurement time as a UTC instant. Serialization does not convert measurement units.
 */
public record CreateSensorReadingRequest(
        @NotBlank @Size(max = 100) String eventIdentifier,
        @NotNull @PastOrPresent Instant measuredAt,
        Boolean leakSignal,
        @DecimalMin("0") @DecimalMax("100") @Digits(integer = 4, fraction = 2) BigDecimal humidity,
        @DecimalMin("0") @Digits(integer = 7, fraction = 3) BigDecimal waterLevel,
        @DecimalMin("0") @Digits(integer = 7, fraction = 3) BigDecimal flowRate) {
}