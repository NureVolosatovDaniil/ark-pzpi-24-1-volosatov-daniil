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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "resident_report", schema = "public")
public class ResidentReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "report_id", nullable = false)
    private UUID reportId;

    @Column(name = "report_description", nullable = false, columnDefinition = "text")
    private String reportDescription;

    @Column(name = "report_status", nullable = false, length = 30)
    private String reportStatus;

    @Generated(event = EventType.INSERT)
    @Column(name = "report_created_at", nullable = false, columnDefinition = "timestamptz", insertable = false)
    private Instant reportCreatedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "report_attachments", nullable = true, columnDefinition = "jsonb")
    private String reportAttachments;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_report_user"))
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "zone_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_report_zone"))
    private Zone zone;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "incident_id", nullable = true,
            foreignKey = @ForeignKey(name = "fk_report_incident"))
    private Incident incident;

    protected ResidentReport() {
    }

    public ResidentReport(String reportDescription, String reportStatus, User user, Zone zone) {
        this.reportDescription = reportDescription;
        this.reportStatus = reportStatus;
        this.user = user;
        this.zone = zone;
    }

    public UUID getReportId() {
        return reportId;
    }

    public String getReportDescription() {
        return reportDescription;
    }

    public void setReportDescription(String reportDescription) {
        this.reportDescription = reportDescription;
    }

    public String getReportStatus() {
        return reportStatus;
    }

    public void setReportStatus(String reportStatus) {
        this.reportStatus = reportStatus;
    }

    public Instant getReportCreatedAt() {
        return reportCreatedAt;
    }

    public void setReportCreatedAt(Instant reportCreatedAt) {
        this.reportCreatedAt = reportCreatedAt;
    }

    public String getReportAttachments() {
        return reportAttachments;
    }

    public void setReportAttachments(String reportAttachments) {
        this.reportAttachments = reportAttachments;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Zone getZone() {
        return zone;
    }

    public void setZone(Zone zone) {
        this.zone = zone;
    }

    public Incident getIncident() {
        return incident;
    }

    public void setIncident(Incident incident) {
        this.incident = incident;
    }
}