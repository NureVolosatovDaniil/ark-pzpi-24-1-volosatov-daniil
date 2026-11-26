package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import ua.nure.leaktrack.service.DomainValues.RuleOperator;
import ua.nure.leaktrack.service.DomainValues.RuleParameter;

public record UpdateDetectionRuleRequest(
        @NotNull RuleParameter parameter,
        @NotNull RuleOperator operator,
        @NotNull @Digits(integer = 9, fraction = 3) BigDecimal threshold,
        @NotNull Boolean enabled) {
}