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
@Table(name = "repair_record", schema = "public")
public class RepairRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "repair_id", nullable = false)
    private UUID repairId;

    @Column(name = "repair_description", nullable = false, columnDefinition = "text")
    private String repairDescription;

    @Column(name = "repair_completed_at", nullable = false, columnDefinition = "timestamptz")
    private Instant repairCompletedAt;

    @Column(name = "repair_verification_result", nullable = true, length = 30)
    private String repairVerificationResult;

    @Column(name = "repair_verified_by", nullable = true)
    private UUID repairVerifiedBy;

    @Column(name = "repair_verified_at", nullable = true, columnDefinition = "timestamptz")
    private Instant repairVerifiedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "user_id", nullable = true,
            foreignKey = @ForeignKey(name = "fk_repair_user"))
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "work_order_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_repair_work_order"))
    private WorkOrder workOrder;

    protected RepairRecord() {
    }

    public RepairRecord(String repairDescription, Instant repairCompletedAt, WorkOrder workOrder) {
        this.repairDescription = repairDescription;
        this.repairCompletedAt = repairCompletedAt;
        this.workOrder = workOrder;
    }

    public UUID getRepairId() {
        return repairId;
    }

    public String getRepairDescription() {
        return repairDescription;
    }

    public void setRepairDescription(String repairDescription) {
        this.repairDescription = repairDescription;
    }

    public Instant getRepairCompletedAt() {
        return repairCompletedAt;
    }

    public void setRepairCompletedAt(Instant repairCompletedAt) {
        this.repairCompletedAt = repairCompletedAt;
    }

    public String getRepairVerificationResult() {
        return repairVerificationResult;
    }

    public void setRepairVerificationResult(String repairVerificationResult) {
        this.repairVerificationResult = repairVerificationResult;
    }

    public UUID getRepairVerifiedBy() {
        return repairVerifiedBy;
    }

    public void setRepairVerifiedBy(UUID repairVerifiedBy) {
        this.repairVerifiedBy = repairVerifiedBy;
    }

    public Instant getRepairVerifiedAt() {
        return repairVerifiedAt;
    }

    public void setRepairVerifiedAt(Instant repairVerifiedAt) {
        this.repairVerifiedAt = repairVerifiedAt;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public WorkOrder getWorkOrder() {
        return workOrder;
    }

    public void setWorkOrder(WorkOrder workOrder) {
        this.workOrder = workOrder;
    }
}