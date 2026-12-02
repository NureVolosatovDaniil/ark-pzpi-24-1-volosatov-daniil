package ua.nure.leaktrack.service;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.nure.leaktrack.dto.BuildingRequest;
import ua.nure.leaktrack.dto.BuildingResponse;
import ua.nure.leaktrack.dto.CreateZoneRequest;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.UpdateZoneRequest;
import ua.nure.leaktrack.dto.ZoneResponse;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.Building;
import ua.nure.leaktrack.persistence.entity.Zone;
import ua.nure.leaktrack.persistence.repository.BuildingRepository;
import ua.nure.leaktrack.persistence.repository.ZoneRepository;

import static ua.nure.leaktrack.persistence.entity.UserRole.*;
import static ua.nure.leaktrack.service.QueryFilters.*;

@Service
@Transactional(readOnly = true)
public class BuildingService {
    private final BuildingRepository buildings;
    private final ZoneRepository zones;
    private final AccessService access;
    private final ApiMapper mapper;
    private final SubscriptionService subscriptions;
    public BuildingService(BuildingRepository buildings, ZoneRepository zones, AccessService access,
                           ApiMapper mapper, SubscriptionService subscriptions) {
        this.buildings = buildings;
        this.zones = zones;
        this.access = access;
        this.mapper = mapper;
        this.subscriptions = subscriptions;
    }
    public PageResponse<BuildingResponse> buildings(int page, int size) {
        return PageResponse.of(buildings.findAll(access.scope("buildingId"),
                page(page, size, "buildingName", "buildingId", false)).map(mapper::building));
    }
    public BuildingResponse building(UUID id) {
        access.building(id);
        return mapper.building(buildings.findById(id).orElseThrow(ApiException::notFound));
    }
    @Transactional
    public BuildingResponse saveBuilding(UUID id, BuildingRequest request) {
        access.require(ADMINISTRATOR);
        Building building = id == null ? new Building(request.name().strip(), request.address().strip())
                : buildings.findById(id).orElseThrow(ApiException::notFound);
        building.setBuildingName(request.name().strip()); building.setBuildingAddress(request.address().strip());
        return mapper.building(buildings.saveAndFlush(building));
    }
    public PageResponse<ZoneResponse> zones(UUID buildingId, int page, int size) {
        return PageResponse.of(zones.findAll(access.<Zone>scope("building.buildingId")
                .and(eq("building.buildingId", buildingId)), page(page, size, "zoneName", "zoneId", false)).map(mapper::zone));
    }
    public ZoneResponse zone(UUID id) {
        Zone zone = zones.findById(id).orElseThrow(ApiException::notFound);
        access.building(zone.getBuilding().getBuildingId());
        return mapper.zone(zone);
    }
    @Transactional
    public ZoneResponse createZone(CreateZoneRequest request) {
        access.require(ADMINISTRATOR);
        subscriptions.requireZoneCapacity(request.buildingId());
        Zone zone = new Zone(request.name().strip(), buildings.findById(request.buildingId()).orElseThrow(ApiException::notFound));
        zone.setZoneDescription(request.description());
        return mapper.zone(zones.saveAndFlush(zone));
    }
    @Transactional
    public ZoneResponse updateZone(UUID id, UpdateZoneRequest request) {
        access.require(ADMINISTRATOR);
        Zone zone = zones.findById(id).orElseThrow(ApiException::notFound);
        zone.setZoneName(request.name().strip()); zone.setZoneDescription(request.description());
        return mapper.zone(zone);
    }
}