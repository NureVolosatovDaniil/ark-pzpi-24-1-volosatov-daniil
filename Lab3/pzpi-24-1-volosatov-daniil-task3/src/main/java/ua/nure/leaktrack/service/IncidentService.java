package ua.nure.leaktrack.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.nure.leaktrack.dto.CreateIncidentRequest;
import ua.nure.leaktrack.dto.IncidentHistoryResponse;
import ua.nure.leaktrack.dto.IncidentResponse;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.Incident;
import ua.nure.leaktrack.persistence.entity.IncidentStatusHistory;
import ua.nure.leaktrack.persistence.entity.Zone;
import ua.nure.leaktrack.persistence.repository.IncidentRepository;
import ua.nure.leaktrack.persistence.repository.IncidentStatusHistoryRepository;
import ua.nure.leaktrack.persistence.repository.ZoneRepository;

import static ua.nure.leaktrack.persistence.entity.UserRole.*;
import static ua.nure.leaktrack.service.QueryFilters.*;

@Service
@Transactional(readOnly = true)
public class IncidentService {
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "NEW", Set.of("CONFIRMED", "REJECTED"), "CONFIRMED", Set.of("IN_PROGRESS"),
            "IN_PROGRESS", Set.of("AWAITING_VERIFICATION"),
            "AWAITING_VERIFICATION", Set.of("IN_PROGRESS", "CLOSED"));
    private final IncidentRepository incidents;
    private final ZoneRepository zones;
    private final IncidentStatusHistoryRepository history;
    private final AccessService access;
    private final ApiMapper mapper;
    private final EntityManager em;
    private final Clock clock;
    public IncidentService(IncidentRepository incidents, ZoneRepository zones, IncidentStatusHistoryRepository history,
                           AccessService access, ApiMapper mapper, EntityManager em, Clock clock) {
        this.incidents = incidents;
        this.zones = zones;
        this.history = history;
        this.access = access;
        this.mapper = mapper;
        this.em = em;
        this.clock = clock;
    }
    public PageResponse<IncidentResponse> list(UUID buildingId, UUID zoneId, String status,
                                              Instant from, Instant to, int page, int size) {
        access.require(ADMINISTRATOR, DISPATCHER, TECHNICIAN);
        if (status != null && !Set.of("NEW", "CONFIRMED", "IN_PROGRESS", "AWAITING_VERIFICATION", "CLOSED", "REJECTED").contains(status))
            throw ApiException.invalid("INVALID_STATUS");
        return PageResponse.of(incidents.findAll(access.incidents().and(eq("zone.building.buildingId", buildingId))
                .and(eq("zone.zoneId", zoneId)).and(eq("incidentStatus", status))
                .and(range("incidentCreatedAt", from, to)),
                page(page, size, "incidentCreatedAt", "incidentId", true)).map(mapper::incident));
    }
    public IncidentResponse get(UUID id) { return mapper.incident(visible(id)); }
    public Incident visible(UUID id) {
        access.require(ADMINISTRATOR, DISPATCHER, TECHNICIAN);
        Incident incident = incidents.findById(id).orElseThrow(ApiException::notFound);
        access.incident(incident);
        return incident;
    }
    @Transactional
    public IncidentResponse create(CreateIncidentRequest request) {
        access.require(DISPATCHER);
        Zone zone = zones.findById(request.zoneId()).orElseThrow(ApiException::notFound);
        access.building(zone.getBuilding().getBuildingId());
        return mapper.incident(newIncident(zone, "MANUAL"));
    }
    @Transactional
    public Incident newIncident(Zone zone, String source) {
        access.require(DISPATCHER);
        access.building(zone.getBuilding().getBuildingId());
        em.find(Zone.class, zone.getZoneId(), LockModeType.PESSIMISTIC_WRITE);
        Incident incident = incidents.saveAndFlush(new Incident("NEW", source, zone));
        addHistory(incident, null, "NEW");
        return incident;
    }
    @Transactional
    public IncidentResponse confirm(UUID id) {
        access.require(DISPATCHER);
        Incident incident = lock(id);
        transition(incident, "CONFIRMED");
        incident.setIncidentConfirmedAt(clock.instant());
        return mapper.incident(incident);
    }
    @Transactional
    public Incident lock(UUID id) {
        Incident incident = visible(id);
        // Refresh after acquiring the lock so concurrent requests cannot act on stale managed state.
        em.find(Zone.class, incident.getZone().getZoneId(), LockModeType.PESSIMISTIC_WRITE);
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        return incident;
    }
    public PageResponse<IncidentHistoryResponse> history(UUID id, int page, int size) {
        visible(id);
        return PageResponse.of(history.findAll(eq("incident.incidentId", id),
                page(page, size, "historyChangedAt", "historyId", false)).map(mapper::history));
    }
    /** Records a state change and its actor in the caller's transaction, with the incident already locked. */
    @Transactional
    public void transition(Incident incident, String next) {
        access.require(DISPATCHER, TECHNICIAN);
        access.incident(incident);
        String old = incident.getIncidentStatus();
        if (!TRANSITIONS.getOrDefault(old, Set.of()).contains(next))
            throw ApiException.conflict("INVALID_INCIDENT_TRANSITION");
        incident.setIncidentStatus(next);
        if ("CLOSED".equals(next)) incident.setIncidentClosedAt(clock.instant());
        addHistory(incident, old, next);
    }
    @Transactional
    public IncidentResponse reject(UUID id, String reason) {
        access.require(DISPATCHER);
        Incident incident=lock(id);
        if (reason == null || reason.isBlank() || reason.length()>4000) throw ApiException.invalid("INVALID_REJECTION_REASON");
        incident.setRejectionReason(reason.strip());
        transition(incident,"REJECTED");
        return mapper.incident(incident);
    }
    private void addHistory(Incident incident, String old, String next) {
        IncidentStatusHistory event = new IncidentStatusHistory(clock.instant(), next, incident);
        event.setHistoryOldStatus(old); event.setUser(access.current()); history.save(event);
    }
}