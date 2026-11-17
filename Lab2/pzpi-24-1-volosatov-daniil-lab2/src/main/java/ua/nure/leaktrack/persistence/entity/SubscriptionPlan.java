package ua.nure.leaktrack.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "subscription_plan", schema = "public")
public class SubscriptionPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Column(name = "plan_name", nullable = false, length = 100)
    private String planName;

    @Column(name = "plan_zone_limit", nullable = false)
    private Integer planZoneLimit;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "plan_features", nullable = true, columnDefinition = "jsonb")
    private String planFeatures;

    @Column(name = "plan_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal planPrice;

    protected SubscriptionPlan() {
    }

    public SubscriptionPlan(String planName, Integer planZoneLimit, BigDecimal planPrice) {
        this.planName = planName;
        this.planZoneLimit = planZoneLimit;
        this.planPrice = planPrice;
    }

    public UUID getPlanId() {
        return planId;
    }

    public String getPlanName() {
        return planName;
    }

    public void setPlanName(String planName) {
        this.planName = planName;
    }

    public Integer getPlanZoneLimit() {
        return planZoneLimit;
    }

    public void setPlanZoneLimit(Integer planZoneLimit) {
        this.planZoneLimit = planZoneLimit;
    }

    public String getPlanFeatures() {
        return planFeatures;
    }

    public void setPlanFeatures(String planFeatures) {
        this.planFeatures = planFeatures;
    }

    public BigDecimal getPlanPrice() {
        return planPrice;
    }

    public void setPlanPrice(BigDecimal planPrice) {
        this.planPrice = planPrice;
    }
}