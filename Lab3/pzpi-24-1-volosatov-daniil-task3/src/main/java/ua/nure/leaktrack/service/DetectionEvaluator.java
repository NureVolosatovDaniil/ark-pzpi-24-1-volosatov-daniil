package ua.nure.leaktrack.service;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;
import ua.nure.leaktrack.persistence.entity.DetectionRule;
import ua.nure.leaktrack.persistence.entity.SensorReading;

/** Evaluates enabled rules independently; one matching rule is sufficient to flag a reading. */
@Component
public class DetectionEvaluator {
    public record Match(String parameter, String operator, BigDecimal threshold, BigDecimal observed) { }

    public List<Match> evaluate(SensorReading reading, List<DetectionRule> rules) {
        return rules.stream().filter(rule -> Boolean.TRUE.equals(rule.getRuleEnabled()))
                .map(rule -> match(reading, rule)).filter(java.util.Objects::nonNull).toList();
    }

    public boolean hasRequiredMeasurements(SensorReading reading, List<DetectionRule> rules) {
        var enabled = rules.stream().filter(rule -> Boolean.TRUE.equals(rule.getRuleEnabled())).toList();
        return !enabled.isEmpty() && enabled.stream().allMatch(rule -> value(reading, rule.getRuleParameter()) != null);
    }

    private Match match(SensorReading reading, DetectionRule rule) {
        BigDecimal observed = value(reading, rule.getRuleParameter());
        if (observed == null) return null;
        int comparison = observed.compareTo(rule.getRuleThreshold());
        boolean matches = switch (DomainValues.RuleOperator.valueOf(rule.getRuleOperator())) {
            case GT -> comparison > 0;
            case GE -> comparison >= 0;
            case LT -> comparison < 0;
            case LE -> comparison <= 0;
            case EQ -> comparison == 0;
            case NE -> comparison != 0;
        };
        return matches ? new Match(rule.getRuleParameter(), rule.getRuleOperator(), rule.getRuleThreshold(), observed) : null;
    }

    private BigDecimal value(SensorReading reading, String parameter) {
        return switch (DomainValues.RuleParameter.valueOf(parameter)) {
            case LEAK_SIGNAL -> reading.getLeakSignal() == null ? null
                    : reading.getLeakSignal() ? BigDecimal.ONE : BigDecimal.ZERO;
            case HUMIDITY -> reading.getHumidity();
            case WATER_LEVEL -> reading.getWaterLevel();
            case FLOW_RATE -> reading.getFlowRate();
        };
    }
}