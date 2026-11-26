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

@Entity
@Table(name = "incident_status_history", schema = "public")
public class IncidentStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "history_id", nullable = false)
    private UUID historyId;

    @Column(name = "history_changed_at", nullable = false, columnDefinition = "timestamptz")
    private Instant historyChangedAt;

    @Column(name = "history_old_status", nullable = true, length = 30)
    private String historyOldStatus;

    @Column(name = "history_new_status", nullable = false, length = 30)
    private String historyNewStatus;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "user_id", nullable = true,
            foreignKey = @ForeignKey(name = "fk_history_user"))
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_history_incident"))
    private Incident incident;

    protected IncidentStatusHistory() {
    }

    public IncidentStatusHistory(Instant historyChangedAt, String historyNewStatus, Incident incident) {
        this.historyChangedAt = historyChangedAt;
        this.historyNewStatus = historyNewStatus;
        this.incident = incident;
    }

    public UUID getHistoryId() {
        return historyId;
    }

    public Instant getHistoryChangedAt() {
        return historyChangedAt;
    }

    public void setHistoryChangedAt(Instant historyChangedAt) {
        this.historyChangedAt = historyChangedAt;
    }

    public String getHistoryOldStatus() {
        return historyOldStatus;
    }

    public void setHistoryOldStatus(String historyOldStatus) {
        this.historyOldStatus = historyOldStatus;
    }

    public String getHistoryNewStatus() {
        return historyNewStatus;
    }

    public void setHistoryNewStatus(String historyNewStatus) {
        this.historyNewStatus = historyNewStatus;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Incident getIncident() {
        return incident;
    }

    public void setIncident(Incident incident) {
        this.incident = incident;
    }
}