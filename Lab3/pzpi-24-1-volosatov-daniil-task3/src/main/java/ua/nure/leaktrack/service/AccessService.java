package ua.nure.leaktrack.service;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.Building;
import ua.nure.leaktrack.persistence.entity.Incident;
import ua.nure.leaktrack.persistence.entity.User;
import ua.nure.leaktrack.persistence.entity.UserRole;
import ua.nure.leaktrack.persistence.entity.WorkOrder;
import ua.nure.leaktrack.persistence.repository.BuildingRepository;
import ua.nure.leaktrack.persistence.repository.UserBuildingAccessRepository;
import ua.nure.leaktrack.persistence.repository.UserRepository;
import ua.nure.leaktrack.persistence.repository.WorkOrderRepository;

@Service
@Transactional(readOnly = true)
public class AccessService {
    private final UserRepository users;
    private final UserBuildingAccessRepository accesses;
    private final BuildingRepository buildings;
    private final WorkOrderRepository workOrders;

    public AccessService(UserRepository users, UserBuildingAccessRepository accesses,
                         BuildingRepository buildings, WorkOrderRepository workOrders) {
        this.users = users;
        this.accesses = accesses;
        this.buildings = buildings;
        this.workOrders = workOrders;
    }

    public User current() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) throw ApiException.unauthorized();
        UUID id;
        try { id = UUID.fromString(authentication.getName()); }
        catch (IllegalArgumentException error) { throw ApiException.unauthorized(); }
        User user = users.findById(id).orElseThrow(ApiException::unauthorized);
        if (!"ACTIVE".equals(user.getUserStatus())) throw ApiException.unauthorized();
        return user;
    }

    public User require(UserRole... roles) {
        User user = current();
        if (!Arrays.asList(roles).contains(user.getUserRole())) throw ApiException.forbidden();
        return user;
    }

    public List<UUID> buildingIds() {
        User user = current();
        if (user.getUserRole() == UserRole.ADMINISTRATOR) {
            return buildings.findAll().stream().map(Building::getBuildingId).toList();
        }
        return accesses.findAll(QueryFilters.eq("user.userId", user.getUserId())).stream()
                .map(access -> access.getBuilding().getBuildingId()).toList();
    }

    public void building(UUID id) {
        // Hide inaccessible resources with the same response as resources that do not exist.
        if (current().getUserRole() != UserRole.ADMINISTRATOR && !buildingIds().contains(id))
            throw ApiException.notFound();
    }

    public <T> Specification<T> scope(String buildingPath) {
        return current().getUserRole() == UserRole.ADMINISTRATOR
                ? QueryFilters.all() : QueryFilters.in(buildingPath, buildingIds());
    }

    public Specification<Incident> incidents() {
        var scope = this.<Incident>scope("zone.building.buildingId");
        User actor = current();
        if (actor.getUserRole() == UserRole.TECHNICIAN) {
            scope = scope.and((root, query, cb) -> {
                var assigned = query.subquery(UUID.class);
                var work = assigned.from(WorkOrder.class);
                assigned.select(work.get("workOrderId")).where(
                        cb.equal(work.get("incident"), root), cb.equal(work.get("user"), actor));
                return cb.exists(assigned);
            });
        }
        return scope;
    }

    public void incident(Incident incident) {
        building(incident.getZone().getBuilding().getBuildingId());
        User actor = current();
        if (actor.getUserRole() == UserRole.TECHNICIAN
                && !workOrders.exists(QueryFilters.<WorkOrder>eq("incident.incidentId", incident.getIncidentId())
                .and(QueryFilters.eq("user.userId", actor.getUserId())))) throw ApiException.notFound();
    }

    public void work(WorkOrder work) {
        building(work.getIncident().getZone().getBuilding().getBuildingId());
        User actor = current();
        if (actor.getUserRole() == UserRole.TECHNICIAN
                && !work.getUser().getUserId().equals(actor.getUserId())) {
            throw ApiException.notFound();
        }
    }
}