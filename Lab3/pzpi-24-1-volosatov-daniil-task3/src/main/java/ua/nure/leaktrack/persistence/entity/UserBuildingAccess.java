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
import java.util.UUID;

@Entity
@Table(name = "user_building_access", schema = "public", uniqueConstraints = {
        @UniqueConstraint(name = "uq_user_building", columnNames = {"user_id", "building_id"})
})
public class UserBuildingAccess {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "access_id", nullable = false)
    private UUID accessId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_access_user"))
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "building_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_access_building"))
    private Building building;

    protected UserBuildingAccess() {
    }

    public UserBuildingAccess(User user, Building building) {
        this.user = user;
        this.building = building;
    }

    public UUID getAccessId() {
        return accessId;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Building getBuilding() {
        return building;
    }

    public void setBuilding(Building building) {
        this.building = building;
    }
}