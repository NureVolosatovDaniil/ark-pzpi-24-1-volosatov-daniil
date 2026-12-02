package ua.nure.leaktrack.service;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.nure.leaktrack.dto.BuildingAccessResponse;
import ua.nure.leaktrack.dto.BuildingResponse;
import ua.nure.leaktrack.dto.BuildingSubscriptionResponse;
import ua.nure.leaktrack.dto.DetectionRuleResponse;
import ua.nure.leaktrack.dto.DeviceResponse;
import ua.nure.leaktrack.dto.IncidentHistoryResponse;
import ua.nure.leaktrack.dto.IncidentResponse;
import ua.nure.leaktrack.dto.RepairRecordResponse;
import ua.nure.leaktrack.dto.ResidentReportResponse;
import ua.nure.leaktrack.dto.SensorReadingResponse;
import ua.nure.leaktrack.dto.SubscriptionPlanResponse;
import ua.nure.leaktrack.dto.UserResponse;
import ua.nure.leaktrack.dto.WorkOrderResponse;
import ua.nure.leaktrack.dto.ZoneResponse;
import ua.nure.leaktrack.persistence.entity.Building;
import ua.nure.leaktrack.persistence.entity.BuildingSubscription;
import ua.nure.leaktrack.persistence.entity.DetectionRule;
import ua.nure.leaktrack.persistence.entity.Device;
import ua.nure.leaktrack.persistence.entity.Incident;
import ua.nure.leaktrack.persistence.entity.IncidentStatusHistory;
import ua.nure.leaktrack.persistence.entity.RepairRecord;
import ua.nure.leaktrack.persistence.entity.ResidentReport;
import ua.nure.leaktrack.persistence.entity.SensorReading;
import ua.nure.leaktrack.persistence.entity.SubscriptionPlan;
import ua.nure.leaktrack.persistence.entity.User;
import ua.nure.leaktrack.persistence.entity.UserBuildingAccess;
import ua.nure.leaktrack.persistence.entity.WorkOrder;
import ua.nure.leaktrack.persistence.entity.Zone;

@Component
public class ApiMapper {
    private final SubscriptionPolicy subscriptions;
    private final JsonMapper json = JsonMapper.builder().build();
    public ApiMapper(SubscriptionPolicy subscriptions) { this.subscriptions = subscriptions; }

    public UserResponse user(User u) { return new UserResponse(u.getUserId(), u.getUserFullName(), u.getUserEmail(),
            u.getUserPhone(), u.getUserRole(), u.getUserStatus(), u.getUserCreatedAt()); }
    public BuildingAccessResponse access(UserBuildingAccess a) { return new BuildingAccessResponse(a.getAccessId(),
            a.getUser().getUserId(), a.getBuilding().getBuildingId()); }
    public BuildingResponse building(Building b) { return new BuildingResponse(b.getBuildingId(), b.getBuildingName(), b.getBuildingAddress()); }
    public ZoneResponse zone(Zone z) { return new ZoneResponse(z.getZoneId(), z.getBuilding().getBuildingId(), z.getZoneName(), z.getZoneDescription()); }
    public DeviceResponse device(Device d) { return new DeviceResponse(d.getDeviceId(), d.getZone().getZoneId(),
            d.getDeviceIdentifier(), d.getDeviceStatus(), d.getLastSeenAt()); }
    public DetectionRuleResponse rule(DetectionRule r) { return new DetectionRuleResponse(r.getRuleId(), r.getZone().getZoneId(),
            r.getRuleParameter(), r.getRuleOperator(), r.getRuleThreshold(), r.getRuleEnabled()); }
    public SensorReadingResponse reading(SensorReading r) { return new SensorReadingResponse(r.getReadingId(),
            r.getDevice().getDeviceId(), r.getEventIdentifier(), r.getMeasuredAt(), r.getLeakSignal(),
            r.getHumidity(), r.getWaterLevel(), r.getFlowRate()); }
    public IncidentResponse incident(Incident i) { return new IncidentResponse(i.getIncidentId(), i.getZone().getZoneId(),
            i.getIncidentStatus(), i.getIncidentSource(), i.getIncidentCreatedAt(), i.getIncidentConfirmedAt(), i.getIncidentClosedAt(), i.getRejectionReason()); }
    public IncidentHistoryResponse history(IncidentStatusHistory h) { return new IncidentHistoryResponse(h.getHistoryId(),
            h.getIncident().getIncidentId(), h.getHistoryChangedAt(), h.getHistoryOldStatus(), h.getHistoryNewStatus(),
            h.getUser() == null ? null : h.getUser().getUserId()); }
    public ResidentReportResponse report(ResidentReport r) { return new ResidentReportResponse(r.getReportId(),
            r.getUser().getUserId(), r.getZone().getZoneId(), r.getReportDescription(), parse(r.getReportAttachments()),
            r.getReportStatus(), r.getReportCreatedAt(), r.getIncident() == null ? null : r.getIncident().getIncidentId(),
            r.getIncident() == null ? null : r.getIncident().getIncidentStatus()); }
    public WorkOrderResponse work(WorkOrder w) { return new WorkOrderResponse(w.getWorkOrderId(), w.getIncident().getIncidentId(),
            w.getUser().getUserId(), w.getWorkOrderStatus(), w.getWorkAssignedAt(), w.getWorkStartedAt(), w.getWorkDueAt()); }
    public RepairRecordResponse repair(RepairRecord r) { return new RepairRecordResponse(r.getRepairId(), r.getWorkOrder().getWorkOrderId(),
            r.getUser() == null ? null : r.getUser().getUserId(), r.getRepairDescription(), r.getRepairCompletedAt(),
            r.getRepairVerificationResult(), r.getRepairVerifiedBy(), r.getRepairVerifiedAt()); }
    public SubscriptionPlanResponse plan(SubscriptionPlan p) { return new SubscriptionPlanResponse(p.getPlanId(), p.getPlanName(),
            p.getPlanZoneLimit(), parse(p.getPlanFeatures()), p.getPlanPrice()); }
    public BuildingSubscriptionResponse subscription(BuildingSubscription s) { return new BuildingSubscriptionResponse(s.getSubscriptionId(),
            s.getBuilding().getBuildingId(), s.getPlan().getPlanId(), s.getSubscriptionStartDate(), s.getSubscriptionEndDate(),
            s.getSubscriptionStatus(), subscriptions.effectiveActive(s)); }
    private JsonNode parse(String value) { return value == null ? null : json.readTree(value); }
}