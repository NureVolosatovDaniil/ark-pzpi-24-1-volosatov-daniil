package ua.nure.leaktrack.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import tools.jackson.databind.JsonNode;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.service.DomainValues.RuleOperator;
import ua.nure.leaktrack.service.DomainValues.RuleParameter;

public final class InputRules {
    private InputRules() { }
    public static String email(String input) { return input.strip().toLowerCase(Locale.ROOT); }
    public static void password(String value) {
        if (value == null || value.length() < 12 || value.getBytes(StandardCharsets.UTF_8).length > 72)
            throw ApiException.invalid("INVALID_PASSWORD_LENGTH");
    }
    public static String json(JsonNode value, boolean array) {
        if (value == null || value.isNull()) return null;
        if ((array ? !value.isArray() : !value.isObject())
                || value.toString().getBytes(StandardCharsets.UTF_8).length > 8192)
            throw ApiException.invalid("INVALID_JSON_METADATA");
        return value.toString();
    }
    public static void rule(RuleParameter parameter, RuleOperator operator, BigDecimal threshold) {
        if (threshold.signum() < 0
                || (parameter == RuleParameter.HUMIDITY && threshold.compareTo(BigDecimal.valueOf(100)) > 0)
                || (parameter == RuleParameter.LEAK_SIGNAL
                && ((operator != RuleOperator.EQ && operator != RuleOperator.NE)
                || (threshold.compareTo(BigDecimal.ZERO) != 0 && threshold.compareTo(BigDecimal.ONE) != 0))))
            throw ApiException.invalid("INVALID_DETECTION_RULE");
    }
}