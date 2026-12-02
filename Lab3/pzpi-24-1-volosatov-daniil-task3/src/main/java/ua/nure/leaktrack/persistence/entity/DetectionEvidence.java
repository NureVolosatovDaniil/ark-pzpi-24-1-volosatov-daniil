package ua.nure.leaktrack.persistence.entity;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "detection_evidence", schema = "public", uniqueConstraints =
        @UniqueConstraint(name = "uq_evidence_reading", columnNames = "reading_id"))
public class DetectionEvidence {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "evidence_id", nullable = false)
    private UUID evidenceId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false, foreignKey = @ForeignKey(name = "fk_evidence_incident"))
    private Incident incident;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reading_id", nullable = false, foreignKey = @ForeignKey(name = "fk_evidence_reading"))
    private SensorReading reading;
    @Column(name = "detection_reason", nullable = false, columnDefinition = "text")
    private String detectionReason;
    protected DetectionEvidence() { }
    public DetectionEvidence(Incident incident, SensorReading reading, String reason) {
        this.incident = incident; this.reading = reading; this.detectionReason = reason;
    }
    public UUID getEvidenceId() { return evidenceId; }
    public Incident getIncident() { return incident; }
    public SensorReading getReading() { return reading; }
    public String getDetectionReason() { return detectionReason; }
}
