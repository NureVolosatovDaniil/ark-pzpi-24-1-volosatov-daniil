package ua.nure.leaktrack.persistence.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import ua.nure.leaktrack.persistence.entity.UserBuildingAccess;

public interface UserBuildingAccessRepository extends JpaRepository<UserBuildingAccess, UUID>, JpaSpecificationExecutor<UserBuildingAccess> {
    Optional<UserBuildingAccess> findByUser_UserIdAndBuilding_BuildingId(UUID userId, UUID buildingId);
}