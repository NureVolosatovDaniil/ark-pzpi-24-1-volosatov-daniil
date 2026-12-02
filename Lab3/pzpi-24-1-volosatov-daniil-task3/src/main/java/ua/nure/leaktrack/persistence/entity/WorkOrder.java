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
@Table(name = "work_order", schema = "public")
public class WorkOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "work_order_id", nullable = false)
    private UUID workOrderId;

    @Column(name = "work_order_status", nullable = false, length = 30)
    private String workOrderStatus;

    @Column(name = "work_assigned_at", nullable = false, columnDefinition = "timestamptz")
    private Instant workAssignedAt;

    @Column(name = "work_started_at", nullable = true, columnDefinition = "timestamptz")
    private Instant workStartedAt;

    @Column(name = "work_due_at", nullable = true, columnDefinition = "timestamptz")
    private Instant workDueAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_work_order_incident"))
    private Incident incident;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_work_order_user"))
    private User user;

    protected WorkOrder() {
    }

    public WorkOrder(String workOrderStatus, Instant workAssignedAt, Incident incident, User user) {
        this.workOrderStatus = workOrderStatus;
        this.workAssignedAt = workAssignedAt;
        this.incident = incident;
        this.user = user;
    }

    public UUID getWorkOrderId() {
        return workOrderId;
    }

    public String getWorkOrderStatus() {
        return workOrderStatus;
    }

    public void setWorkOrderStatus(String workOrderStatus) {
        this.workOrderStatus = workOrderStatus;
    }

    public Instant getWorkAssignedAt() {
        return workAssignedAt;
    }

    public void setWorkAssignedAt(Instant workAssignedAt) {
        this.workAssignedAt = workAssignedAt;
    }

    public Instant getWorkStartedAt() {
        return workStartedAt;
    }

    public void setWorkStartedAt(Instant workStartedAt) {
        this.workStartedAt = workStartedAt;
    }

    public Instant getWorkDueAt() {
        return workDueAt;
    }

    public void setWorkDueAt(Instant workDueAt) {
        this.workDueAt = workDueAt;
    }

    public Incident getIncident() {
        return incident;
    }

    public void setIncident(Incident incident) {
        this.incident = incident;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }
}