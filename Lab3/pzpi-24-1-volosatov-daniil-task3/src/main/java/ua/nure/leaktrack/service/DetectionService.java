package ua.nure.leaktrack.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.*;
import ua.nure.leaktrack.persistence.repository.*;
import static ua.nure.leaktrack.service.QueryFilters.*;

@Service
@Transactional
public class DetectionService {
    private final IncidentRepository incidents;
    private final IncidentStatusHistoryRepository history;
    private final DetectionEvidenceRepository evidence;
    private final DetectionRuleRepository rules;
    private final DeviceRepository devices;
    private final SensorReadingRepository readings;
    private final DetectionEvaluator evaluator;
    private final EntityManager em;
    private final Clock clock;
    private final Duration freshness;
    public DetectionService(IncidentRepository incidents, IncidentStatusHistoryRepository history,
            DetectionEvidenceRepository evidence, DetectionRuleRepository rules, DeviceRepository devices,
            SensorReadingRepository readings, DetectionEvaluator evaluator, EntityManager em, Clock clock,
            @Value("${leaktrack.verification-freshness:5m}") Duration freshness) {
        if (freshness.isNegative() || freshness.isZero()) throw new IllegalArgumentException("Freshness must be positive");
        this.incidents=incidents; this.history=history; this.evidence=evidence; this.rules=rules;
        this.devices=devices; this.readings=readings; this.evaluator=evaluator; this.em=em; this.clock=clock; this.freshness=freshness;
    }
    public void process(SensorReading reading) {
        Zone zone=reading.getDevice().getZone();
        em.find(Zone.class,zone.getZoneId(),LockModeType.PESSIMISTIC_WRITE);
        var matches=evaluator.evaluate(reading,rules.findAll(eq("zone.zoneId",zone.getZoneId())));
        if (matches.isEmpty()) return;
        // Ingestion holds the zone lock. All incident writers acquire zone before incident locks.
        var terminal=history.findAll(QueryFilters.<IncidentStatusHistory>eq("incident.zone.zoneId",zone.getZoneId())
                .and(in("historyNewStatus",Set.of("CLOSED","REJECTED"))),
                page(0,1,"historyChangedAt","historyId",true)).getContent();
        if (!terminal.isEmpty() && !reading.getMeasuredAt().isAfter(terminal.getFirst().getHistoryChangedAt())) return;
        var active=incidents.findAll(QueryFilters.<Incident>eq("zone.zoneId",zone.getZoneId())
                .and(in("incidentStatus",Set.of("NEW","CONFIRMED","IN_PROGRESS","AWAITING_VERIFICATION"))),
                page(0,1,"incidentCreatedAt","incidentId",false)).getContent();
        Incident incident;
        if (active.isEmpty()) {
            incident=incidents.saveAndFlush(new Incident("NEW","SENSOR",zone));
            history.save(new IncidentStatusHistory(clock.instant(),"NEW",incident));
        } else {
            incident=active.getFirst();
            em.refresh(incident,LockModeType.PESSIMISTIC_WRITE);
        }
        String reason=matches.stream().map(match -> match.parameter()+" "+match.operator()+" "+match.threshold()
                +"; observed="+match.observed()).collect(java.util.stream.Collectors.joining(" | "));
        evidence.save(new DetectionEvidence(incident,reading,reason));
    }
    public void requireNormalReadings(RepairRecord repair) {
        Incident incident=repair.getWorkOrder().getIncident();
        if (!"SENSOR".equals(incident.getIncidentSource())
                && !evidence.exists(eq("incident.incidentId",incident.getIncidentId()))) return;
        UUID zoneId=incident.getZone().getZoneId();
        var configured=rules.findAll(eq("zone.zoneId",zoneId));
        var active=devices.findAll(QueryFilters.<Device>eq("zone.zoneId",zoneId).and(eq("deviceStatus","ACTIVE")));
        if (active.isEmpty()) throw ApiException.conflict("FRESH_NORMAL_READINGS_REQUIRED");
        for (Device device:active) {
            var latest=readings.findAll(QueryFilters.<SensorReading>eq("device.deviceId",device.getDeviceId()),
                    page(0,1,"measuredAt","readingId",true)).getContent();
            if (latest.isEmpty()) throw ApiException.conflict("FRESH_NORMAL_READINGS_REQUIRED");
            SensorReading value=latest.getFirst();
            if (!value.getMeasuredAt().isAfter(repair.getRepairCompletedAt())
                    || value.getMeasuredAt().isBefore(clock.instant().minus(freshness))
                    || value.getMeasuredAt().isAfter(clock.instant())
                    || !evaluator.hasRequiredMeasurements(value,configured)
                    || !evaluator.evaluate(value,configured).isEmpty())
                throw ApiException.conflict("FRESH_NORMAL_READINGS_REQUIRED");
            // Equal measurement timestamps have no causal ordering: every tied event must be normal.
            var simultaneous=readings.findAll(QueryFilters.<SensorReading>eq("device.deviceId",device.getDeviceId())
                    .and(eq("measuredAt",value.getMeasuredAt())));
            for(SensorReading other:simultaneous) {
                if(!evaluator.hasRequiredMeasurements(other,configured) || !evaluator.evaluate(other,configured).isEmpty())
                    throw ApiException.conflict("FRESH_NORMAL_READINGS_REQUIRED");
            }
        }
    }
}
