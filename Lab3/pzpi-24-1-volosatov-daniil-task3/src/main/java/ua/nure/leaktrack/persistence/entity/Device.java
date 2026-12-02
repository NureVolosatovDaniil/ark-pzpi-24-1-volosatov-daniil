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
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "device", schema = "public", uniqueConstraints = {
        @UniqueConstraint(name = "device_device_identifier_key", columnNames = {"device_identifier"})
})
public class Device {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "device_id", nullable = false)
    private UUID deviceId;

    @Column(name = "device_identifier", nullable = false, length = 100)
    private String deviceIdentifier;

    @Column(name = "device_status", nullable = false, length = 30)
    private String deviceStatus;

    @Column(name = "last_seen_at", nullable = true, columnDefinition = "timestamptz")
    private Instant lastSeenAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "zone_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_device_zone"))
    private Zone zone;

    @Column(name = "device_credential_hash", nullable = true, length = 255)
    private String credentialHash;

    public String getCredentialHash() { return credentialHash; }
    public void setCredentialHash(String value) { credentialHash = value; }

    protected Device() {
    }

    public Device(String deviceIdentifier, String deviceStatus, Zone zone) {
        this.deviceIdentifier = deviceIdentifier;
        this.deviceStatus = deviceStatus;
        this.zone = zone;
    }

    public UUID getDeviceId() {
        return deviceId;
    }

    public String getDeviceIdentifier() {
        return deviceIdentifier;
    }

    public void setDeviceIdentifier(String deviceIdentifier) {
        this.deviceIdentifier = deviceIdentifier;
    }

    public String getDeviceStatus() {
        return deviceStatus;
    }

    public void setDeviceStatus(String deviceStatus) {
        this.deviceStatus = deviceStatus;
    }

    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public void setLastSeenAt(Instant lastSeenAt) {
        this.lastSeenAt = lastSeenAt;
    }

    public Zone getZone() {
        return zone;
    }

    public void setZone(Zone zone) {
        this.zone = zone;
    }
}