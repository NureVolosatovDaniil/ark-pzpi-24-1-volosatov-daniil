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
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sensor_reading", schema = "public", uniqueConstraints = {
        @UniqueConstraint(name = "uq_device_event", columnNames = {"device_id", "event_identifier"})
})
public class SensorReading {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "reading_id", nullable = false)
    private UUID readingId;

    @Column(name = "event_identifier", nullable = false, length = 100)
    private String eventIdentifier;

    @Column(name = "measured_at", nullable = false, columnDefinition = "timestamptz")
    private Instant measuredAt;

    @Column(name = "leak_signal", nullable = true)
    private Boolean leakSignal;

    @Column(name = "humidity", nullable = true, precision = 6, scale = 2)
    private BigDecimal humidity;

    @Column(name = "water_level", nullable = true, precision = 10, scale = 3)
    private BigDecimal waterLevel;

    @Column(name = "flow_rate", nullable = true, precision = 10, scale = 3)
    private BigDecimal flowRate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "device_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_reading_device"))
    private Device device;

    protected SensorReading() {
    }

    public SensorReading(String eventIdentifier, Instant measuredAt, Device device) {
        this.eventIdentifier = eventIdentifier;
        this.measuredAt = measuredAt;
        this.device = device;
    }

    public UUID getReadingId() {
        return readingId;
    }

    public String getEventIdentifier() {
        return eventIdentifier;
    }

    public void setEventIdentifier(String eventIdentifier) {
        this.eventIdentifier = eventIdentifier;
    }

    public Instant getMeasuredAt() {
        return measuredAt;
    }

    public void setMeasuredAt(Instant measuredAt) {
        this.measuredAt = measuredAt;
    }

    public Boolean getLeakSignal() {
        return leakSignal;
    }

    public void setLeakSignal(Boolean leakSignal) {
        this.leakSignal = leakSignal;
    }

    public BigDecimal getHumidity() {
        return humidity;
    }

    public void setHumidity(BigDecimal humidity) {
        this.humidity = humidity;
    }

    public BigDecimal getWaterLevel() {
        return waterLevel;
    }

    public void setWaterLevel(BigDecimal waterLevel) {
        this.waterLevel = waterLevel;
    }

    public BigDecimal getFlowRate() {
        return flowRate;
    }

    public void setFlowRate(BigDecimal flowRate) {
        this.flowRate = flowRate;
    }

    public Device getDevice() {
        return device;
    }

    public void setDevice(Device device) {
        this.device = device;
    }
}