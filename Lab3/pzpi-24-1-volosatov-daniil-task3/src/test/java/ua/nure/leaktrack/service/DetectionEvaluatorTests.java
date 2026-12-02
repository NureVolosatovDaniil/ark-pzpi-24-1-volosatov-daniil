package ua.nure.leaktrack.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import ua.nure.leaktrack.persistence.entity.DetectionRule;
import ua.nure.leaktrack.persistence.entity.SensorReading;

import static org.assertj.core.api.Assertions.assertThat;

class DetectionEvaluatorTests {
    private final DetectionEvaluator evaluator = new DetectionEvaluator();

    @ParameterizedTest
    @CsvSource({"GT,70,false", "GT,70.01,true", "GE,70,true", "LT,69.99,true", "LT,70,false",
            "LE,70,true", "EQ,70.00,true", "EQ,70.01,false", "NE,70,false", "NE,69.99,true"})
    void numericOperatorsRespectThresholdBoundariesAndIgnoreScale(String operator, String value, boolean expected) {
        SensorReading reading = reading();
        reading.setHumidity(new BigDecimal(value));
        assertThat(evaluator.evaluate(reading, List.of(rule("HUMIDITY", operator, "70"))).isEmpty())
                .isEqualTo(!expected);
    }

    @Test
    void anyMatchingIndicatorFlagsTheReadingAndReturnsItsReason() {
        SensorReading reading = reading();
        reading.setLeakSignal(true);
        reading.setHumidity(new BigDecimal("40"));
        var matches = evaluator.evaluate(reading, List.of(rule("HUMIDITY", "GT", "70"), rule("LEAK_SIGNAL", "EQ", "1")));
        assertThat(matches).hasSize(1);
        assertThat(matches.getFirst().parameter()).isEqualTo("LEAK_SIGNAL");
        assertThat(matches.getFirst().observed()).isEqualByComparingTo("1");
    }

    @Test
    void disabledRulesAndMissingMeasurementsCannotTriggerDetection() {
        DetectionRule disabled = rule("LEAK_SIGNAL", "EQ", "1");
        disabled.setRuleEnabled(false);
        SensorReading reading = reading();
        reading.setLeakSignal(true);
        assertThat(evaluator.evaluate(reading, List.of(disabled, rule("HUMIDITY", "GT", "70")))).isEmpty();
        assertThat(evaluator.hasRequiredMeasurements(reading, List.of(rule("HUMIDITY", "GT", "70")))).isFalse();
        assertThat(evaluator.hasRequiredMeasurements(reading, List.of())).isFalse();
    }

    @Test
    void completeNormalReadingsAreDistinguishedFromMissingData() {
        SensorReading reading = reading();
        reading.setHumidity(new BigDecimal("40"));
        var rules = List.of(rule("HUMIDITY", "GT", "70"));
        assertThat(evaluator.evaluate(reading, rules)).isEmpty();
        assertThat(evaluator.hasRequiredMeasurements(reading, rules)).isTrue();
    }

    private DetectionRule rule(String parameter, String operator, String threshold) {
        return new DetectionRule(parameter, operator, new BigDecimal(threshold), null);
    }

    private SensorReading reading() {
        return new SensorReading("synthetic-event", Instant.parse("2026-01-01T00:00:00Z"), null);
    }
}