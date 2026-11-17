package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;
import ua.nure.leaktrack.service.DomainValues.RuleOperator;
import ua.nure.leaktrack.service.DomainValues.RuleParameter;

public record CreateDetectionRuleRequest(
        @NotNull UUID zoneId,
        @NotNull RuleParameter parameter,
        @NotNull RuleOperator operator,
        @NotNull @Digits(integer = 9, fraction = 3) BigDecimal threshold,
        @NotNull Boolean enabled) {
}