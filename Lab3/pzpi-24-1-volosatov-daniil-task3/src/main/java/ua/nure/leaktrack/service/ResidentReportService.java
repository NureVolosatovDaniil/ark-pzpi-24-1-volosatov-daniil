package ua.nure.leaktrack.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.nure.leaktrack.dto.CreateResidentReportRequest;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.ResidentReportResponse;
import ua.nure.leaktrack.dto.ReviewResidentReportRequest;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.Incident;
import ua.nure.leaktrack.persistence.entity.ResidentReport;
import ua.nure.leaktrack.persistence.entity.User;
import ua.nure.leaktrack.persistence.entity.Zone;
import ua.nure.leaktrack.persistence.repository.ResidentReportRepository;
import ua.nure.leaktrack.persistence.repository.ZoneRepository;

import static ua.nure.leaktrack.persistence.entity.UserRole.*;
import static ua.nure.leaktrack.service.QueryFilters.*;

@Service
@Transactional(readOnly = true)
public class ResidentReportService {
    private final ResidentReportRepository reports;
    private final ZoneRepository zones;
    private final AccessService access;
    private final IncidentService incidents;
    private final ApiMapper mapper;
    private final EntityManager em;
    public ResidentReportService(ResidentReportRepository reports, ZoneRepository zones, AccessService access,
                                 IncidentService incidents, ApiMapper mapper, EntityManager em) {
        this.reports = reports;
        this.zones = zones;
        this.access = access;
        this.incidents = incidents;
        this.mapper = mapper;
        this.em = em;
    }
    public PageResponse<ResidentReportResponse> list(UUID buildingId, UUID zoneId, String status, UUID incidentId,
                                                    Instant from, Instant to, int page, int size) {
        User actor = access.require(ADMINISTRATOR, DISPATCHER, RESIDENT);
        if (status != null && !Set.of("NEW", "LINKED").contains(status)) throw ApiException.invalid("INVALID_STATUS");
        var spec = access.<ResidentReport>scope("zone.building.buildingId")
                .and(eq("zone.building.buildingId", buildingId)).and(eq("zone.zoneId", zoneId))
                .and(eq("reportStatus", status)).and(eq("incident.incidentId", incidentId))
                .and(range("reportCreatedAt", from, to));
        if (actor.getUserRole() == RESIDENT) spec = spec.and(eq("user.userId", actor.getUserId()));
        return PageResponse.of(reports.findAll(spec, page(page, size, "reportCreatedAt", "reportId", true)).map(mapper::report));
    }
    public ResidentReportResponse get(UUID id) {
        User actor = access.require(ADMINISTRATOR, DISPATCHER, RESIDENT);
        ResidentReport report = reports.findById(id).orElseThrow(ApiException::notFound);
        access.building(report.getZone().getBuilding().getBuildingId());
        if (actor.getUserRole() == RESIDENT && !report.getUser().getUserId().equals(actor.getUserId()))
            throw ApiException.notFound();
        return mapper.report(report);
    }
    @Transactional
    public ResidentReportResponse create(CreateResidentReportRequest request) {
        User actor = access.require(RESIDENT);
        Zone zone = zones.findById(request.zoneId()).orElseThrow(ApiException::notFound);
        access.building(zone.getBuilding().getBuildingId());
        ResidentReport report = new ResidentReport(request.description().strip(), "NEW", actor, zone);
        report.setReportAttachments(InputRules.json(request.attachments(), true));
        return mapper.report(reports.saveAndFlush(report));
    }
    @Transactional
    public ResidentReportResponse review(UUID id, ReviewResidentReportRequest request) {
        access.require(DISPATCHER);
        ResidentReport report = reports.findById(id).orElseThrow(ApiException::notFound);
        access.building(report.getZone().getBuilding().getBuildingId());
        em.refresh(report, LockModeType.PESSIMISTIC_WRITE);
        if (!"NEW".equals(report.getReportStatus()) || report.getIncident() != null)
            throw ApiException.conflict("REPORT_ALREADY_REVIEWED");
        Incident incident = request.incidentId() == null ? incidents.newIncident(report.getZone(), "RESIDENT_REPORT")
                : incidents.lock(request.incidentId());
        if (!incident.getZone().getZoneId().equals(report.getZone().getZoneId()))
            throw ApiException.conflict("INCIDENT_ZONE_MISMATCH");
        if ("CLOSED".equals(incident.getIncidentStatus())) throw ApiException.conflict("INCIDENT_CLOSED");
        report.setIncident(incident); report.setReportStatus("LINKED");
        return mapper.report(report);
    }
}