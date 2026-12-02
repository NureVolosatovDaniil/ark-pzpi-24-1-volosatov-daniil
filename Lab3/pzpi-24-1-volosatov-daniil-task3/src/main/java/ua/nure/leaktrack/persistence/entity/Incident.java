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
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

@Entity
@Table(name = "incident", schema = "public")
public class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;

    @Column(name = "incident_status", nullable = false, length = 30)
    private String incidentStatus;

    @Column(name = "incident_source", nullable = false, length = 30)
    private String incidentSource;

    @Generated(event = EventType.INSERT)
    @Column(name = "incident_created_at", nullable = false, columnDefinition = "timestamptz", insertable = false)
    private Instant incidentCreatedAt;

    @Column(name = "incident_confirmed_at", nullable = true, columnDefinition = "timestamptz")
    private Instant incidentConfirmedAt;

    @Column(name = "incident_closed_at", nullable = true, columnDefinition = "timestamptz")
    private Instant incidentClosedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "zone_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_incident_zone"))
    private Zone zone;

    @Column(name = "incident_rejection_reason", nullable = true, columnDefinition = "text")
    private String rejectionReason;

    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String value) { rejectionReason = value; }

    protected Incident() {
    }

    public Incident(String incidentStatus, String incidentSource, Zone zone) {
        this.incidentStatus = incidentStatus;
        this.incidentSource = incidentSource;
        this.zone = zone;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public String getIncidentStatus() {
        return incidentStatus;
    }

    public void setIncidentStatus(String incidentStatus) {
        this.incidentStatus = incidentStatus;
    }

    public String getIncidentSource() {
        return incidentSource;
    }

    public void setIncidentSource(String incidentSource) {
        this.incidentSource = incidentSource;
    }

    public Instant getIncidentCreatedAt() {
        return incidentCreatedAt;
    }

    public void setIncidentCreatedAt(Instant incidentCreatedAt) {
        this.incidentCreatedAt = incidentCreatedAt;
    }

    public Instant getIncidentConfirmedAt() {
        return incidentConfirmedAt;
    }

    public void setIncidentConfirmedAt(Instant incidentConfirmedAt) {
        this.incidentConfirmedAt = incidentConfirmedAt;
    }

    public Instant getIncidentClosedAt() {
        return incidentClosedAt;
    }

    public void setIncidentClosedAt(Instant incidentClosedAt) {
        this.incidentClosedAt = incidentClosedAt;
    }

    public Zone getZone() {
        return zone;
    }

    public void setZone(Zone zone) {
        this.zone = zone;
    }
}