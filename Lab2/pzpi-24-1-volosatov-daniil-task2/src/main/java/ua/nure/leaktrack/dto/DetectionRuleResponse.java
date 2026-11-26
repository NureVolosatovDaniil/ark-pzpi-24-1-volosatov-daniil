package ua.nure.leaktrack.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record DetectionRuleResponse(
        UUID id,
        UUID zoneId,
        String parameter,
        String operator,
        BigDecimal threshold,
        Boolean enabled) {
}