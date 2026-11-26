package ua.nure.leaktrack.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "building", schema = "public")
public class Building {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "building_id", nullable = false)
    private UUID buildingId;

    @Column(name = "building_name", nullable = false, length = 150)
    private String buildingName;

    @Column(name = "building_address", nullable = false, length = 255)
    private String buildingAddress;

    protected Building() {
    }

    public Building(String buildingName, String buildingAddress) {
        this.buildingName = buildingName;
        this.buildingAddress = buildingAddress;
    }

    public UUID getBuildingId() {
        return buildingId;
    }

    public String getBuildingName() {
        return buildingName;
    }

    public void setBuildingName(String buildingName) {
        this.buildingName = buildingName;
    }

    public String getBuildingAddress() {
        return buildingAddress;
    }

    public void setBuildingAddress(String buildingAddress) {
        this.buildingAddress = buildingAddress;
    }
}