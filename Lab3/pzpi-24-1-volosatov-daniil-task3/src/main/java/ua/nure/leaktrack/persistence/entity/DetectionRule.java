package ua.nure.leaktrack.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "detection_rule", schema = "public")
public class DetectionRule {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "rule_id", nullable = false)
    private UUID ruleId;

    @Column(name = "rule_parameter", nullable = false, length = 50)
    private String ruleParameter;

    @Column(name = "rule_operator", nullable = false, length = 20)
    private String ruleOperator;

    @Column(name = "rule_threshold", nullable = false, precision = 12, scale = 3)
    private BigDecimal ruleThreshold;

    @Column(name = "rule_enabled", nullable = false)
    private Boolean ruleEnabled = true;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "zone_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_rule_zone"))
    private Zone zone;

    protected DetectionRule() {
    }

    public DetectionRule(String ruleParameter, String ruleOperator, BigDecimal ruleThreshold, Zone zone) {
        this.ruleParameter = ruleParameter;
        this.ruleOperator = ruleOperator;
        this.ruleThreshold = ruleThreshold;
        this.zone = zone;
    }

    public UUID getRuleId() {
        return ruleId;
    }

    public String getRuleParameter() {
        return ruleParameter;
    }

    public void setRuleParameter(String ruleParameter) {
        this.ruleParameter = ruleParameter;
    }

    public String getRuleOperator() {
        return ruleOperator;
    }

    public void setRuleOperator(String ruleOperator) {
        this.ruleOperator = ruleOperator;
    }

    public BigDecimal getRuleThreshold() {
        return ruleThreshold;
    }

    public void setRuleThreshold(BigDecimal ruleThreshold) {
        this.ruleThreshold = ruleThreshold;
    }

    public Boolean getRuleEnabled() {
        return ruleEnabled;
    }

    public void setRuleEnabled(Boolean ruleEnabled) {
        this.ruleEnabled = ruleEnabled;
    }

    public Zone getZone() {
        return zone;
    }

    public void setZone(Zone zone) {
        this.zone = zone;
    }
}