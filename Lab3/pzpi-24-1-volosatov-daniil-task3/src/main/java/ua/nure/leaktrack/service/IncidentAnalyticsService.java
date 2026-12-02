package ua.nure.leaktrack.service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.nure.leaktrack.persistence.entity.*;
import ua.nure.leaktrack.persistence.repository.*;
import static ua.nure.leaktrack.persistence.entity.UserRole.*;
import static ua.nure.leaktrack.service.QueryFilters.*;

@Service
@Transactional(readOnly=true)
public class IncidentAnalyticsService {
    public record Times(UUID incidentId, Long confirmationSeconds, Long workStartSeconds, Long closureSeconds) { }
    public record Summary(long total,long active,long resolved,double resolvedPercent,Double averageResolutionSeconds,
            Map<UUID,Long> byZone,List<Times> responseTimes) { }
    public record Evidence(UUID id, UUID readingId, Instant measuredAt, String reason) { }
    private final IncidentRepository incidents;
    private final WorkOrderRepository work;
    private final DetectionEvidenceRepository evidence;
    private final AccessService access;
    private final IncidentService service;
    private final SubscriptionService subscriptions;
    public IncidentAnalyticsService(IncidentRepository incidents,WorkOrderRepository work,DetectionEvidenceRepository evidence,
            AccessService access,IncidentService service,SubscriptionService subscriptions) {
        this.incidents=incidents;this.work=work;this.evidence=evidence;this.access=access;this.service=service;this.subscriptions=subscriptions;
    }
    public Summary summary(UUID buildingId,Instant from,Instant to) {
        access.require(ADMINISTRATOR,DISPATCHER);
        access.building(buildingId);
        subscriptions.requireFeature(buildingId,"responseTimeSummaries");
        var records=incidents.findAll(QueryFilters.<Incident>eq("zone.building.buildingId",buildingId)
                .and(range("incidentCreatedAt",from,to)));
        var orders=work.findAll(eq("incident.zone.building.buildingId",buildingId));
        Map<UUID,Instant> starts=new HashMap<>();
        for (WorkOrder order:orders) if (order.getWorkStartedAt()!=null)
            starts.merge(order.getIncident().getIncidentId(),order.getWorkStartedAt(),(a,b)->a.isBefore(b)?a:b);
        List<Times> times=new ArrayList<>(); Map<UUID,Long> zones=new TreeMap<>();
        long active=0,resolved=0,timed=0; double totalSeconds=0;
        for (Incident incident:records) {
            zones.merge(incident.getZone().getZoneId(),1L,Long::sum);
            Long closed=seconds(incident.getIncidentCreatedAt(),incident.getIncidentClosedAt());
            if ("CLOSED".equals(incident.getIncidentStatus())) { resolved++; if(closed!=null) {totalSeconds+=closed;timed++;} }
            else if (!"REJECTED".equals(incident.getIncidentStatus())) active++;
            times.add(new Times(incident.getIncidentId(),seconds(incident.getIncidentCreatedAt(),incident.getIncidentConfirmedAt()),
                    seconds(incident.getIncidentCreatedAt(),starts.get(incident.getIncidentId())),closed));
        }
        return new Summary(records.size(),active,resolved,records.isEmpty()?0:100.0*resolved/records.size(),
                timed==0?null:totalSeconds/timed,Map.copyOf(zones),List.copyOf(times));
    }
    public ua.nure.leaktrack.dto.PageResponse<Evidence> evidence(UUID incidentId,int page,int size) {
        service.visible(incidentId);
        return ua.nure.leaktrack.dto.PageResponse.of(evidence.findAll(eq("incident.incidentId",incidentId),
                page(page,size,"reading.measuredAt","evidenceId",false)).map(value -> new Evidence(value.getEvidenceId(),
                value.getReading().getReadingId(),value.getReading().getMeasuredAt(),value.getDetectionReason())));
    }
    static Long seconds(Instant start,Instant end) {
        if (start==null || end==null || end.isBefore(start)) return null;
        return Duration.between(start,end).getSeconds();
    }
}
