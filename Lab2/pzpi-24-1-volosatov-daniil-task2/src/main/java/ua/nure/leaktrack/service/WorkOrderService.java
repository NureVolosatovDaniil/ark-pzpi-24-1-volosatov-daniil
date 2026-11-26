package ua.nure.leaktrack.service;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.nure.leaktrack.dto.CreateRepairRecordRequest;
import ua.nure.leaktrack.dto.CreateWorkOrderRequest;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.RepairRecordResponse;
import ua.nure.leaktrack.dto.UpdateWorkOrderStatusRequest;
import ua.nure.leaktrack.dto.VerifyRepairRequest;
import ua.nure.leaktrack.dto.WorkOrderResponse;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.Incident;
import ua.nure.leaktrack.persistence.entity.RepairRecord;
import ua.nure.leaktrack.persistence.entity.User;
import ua.nure.leaktrack.persistence.entity.WorkOrder;
import ua.nure.leaktrack.persistence.repository.RepairRecordRepository;
import ua.nure.leaktrack.persistence.repository.UserBuildingAccessRepository;
import ua.nure.leaktrack.persistence.repository.UserRepository;
import ua.nure.leaktrack.persistence.repository.WorkOrderRepository;

import static ua.nure.leaktrack.persistence.entity.UserRole.*;
import static ua.nure.leaktrack.service.QueryFilters.*;

@Service
@Transactional(readOnly = true)
public class WorkOrderService {
    private final WorkOrderRepository workOrders;
    private final RepairRecordRepository repairs;
    private final UserRepository users;
    private final UserBuildingAccessRepository grants;
    private final IncidentService incidents;
    private final AccessService access;
    private final ApiMapper mapper;
    private final EntityManager em;
    private final Clock clock;
    public WorkOrderService(WorkOrderRepository workOrders, RepairRecordRepository repairs, UserRepository users,
                            UserBuildingAccessRepository grants, IncidentService incidents, AccessService access,
                            ApiMapper mapper, EntityManager em, Clock clock) {
        this.workOrders = workOrders;
        this.repairs = repairs;
        this.users = users;
        this.grants = grants;
        this.incidents = incidents;
        this.access = access;
        this.mapper = mapper;
        this.em = em;
        this.clock = clock;
    }
    public PageResponse<WorkOrderResponse> list(UUID buildingId, UUID incidentId, UUID technicianId, String status,
                                               int page, int size) {
        User actor = access.require(ADMINISTRATOR, DISPATCHER, TECHNICIAN);
        if (status != null && !Set.of("ASSIGNED", "IN_PROGRESS", "COMPLETED").contains(status))
            throw ApiException.invalid("INVALID_STATUS");
        var spec = access.<WorkOrder>scope("incident.zone.building.buildingId")
                .and(eq("incident.zone.building.buildingId", buildingId)).and(eq("incident.incidentId", incidentId))
                .and(eq("user.userId", technicianId)).and(eq("workOrderStatus", status));
        if (actor.getUserRole() == TECHNICIAN) spec = spec.and(eq("user.userId", actor.getUserId()));
        return PageResponse.of(workOrders.findAll(spec, page(page, size, "workAssignedAt", "workOrderId", true)).map(mapper::work));
    }
    public WorkOrderResponse get(UUID id) { return mapper.work(visible(id)); }
    private WorkOrder visible(UUID id) {
        access.require(ADMINISTRATOR, DISPATCHER, TECHNICIAN);
        WorkOrder work = workOrders.findById(id).orElseThrow(ApiException::notFound);
        access.work(work); return work;
    }
    @Transactional
    public WorkOrderResponse create(CreateWorkOrderRequest request) {
        access.require(DISPATCHER);
        Incident incident = incidents.lock(request.incidentId());
        if (!"CONFIRMED".equals(incident.getIncidentStatus())) throw ApiException.conflict("INCIDENT_NOT_CONFIRMED");
        if (workOrders.exists(eq("incident.incidentId", incident.getIncidentId())))
            throw ApiException.conflict("WORK_ORDER_ALREADY_EXISTS");
        User technician = users.findById(request.technicianId()).orElseThrow(ApiException::notFound);
        if (technician.getUserRole() != TECHNICIAN || !"ACTIVE".equals(technician.getUserStatus())
                || grants.findByUser_UserIdAndBuilding_BuildingId(technician.getUserId(),
                incident.getZone().getBuilding().getBuildingId()).isEmpty())
            throw ApiException.conflict("TECHNICIAN_NOT_AVAILABLE");
        if (request.dueAt() != null && request.dueAt().isBefore(clock.instant()))
            throw ApiException.invalid("INVALID_DUE_DATE");
        WorkOrder work = new WorkOrder("ASSIGNED", clock.instant(), incident, technician);
        work.setWorkDueAt(request.dueAt());
        return mapper.work(workOrders.saveAndFlush(work));
    }
    @Transactional
    public WorkOrderResponse start(UUID id, UpdateWorkOrderStatusRequest request) {
        access.require(TECHNICIAN);
        WorkOrder work = visible(id);
        Incident incident = incidents.lock(work.getIncident().getIncidentId());
        // The incident lock serializes workflow changes; reload work loaded before acquiring it.
        em.refresh(work);
        if (request.status() != DomainValues.WorkOrderStatus.IN_PROGRESS || !"ASSIGNED".equals(work.getWorkOrderStatus()))
            throw ApiException.conflict("INVALID_WORK_ORDER_TRANSITION");
        incidents.transition(incident, "IN_PROGRESS");
        work.setWorkOrderStatus("IN_PROGRESS");
        work.setWorkStartedAt(clock.instant());
        return mapper.work(work);
    }
    public PageResponse<RepairRecordResponse> repairs(UUID buildingId, UUID incidentId, UUID workOrderId, int page, int size) {
        User actor = access.require(ADMINISTRATOR, DISPATCHER, TECHNICIAN);
        var spec = access.<RepairRecord>scope("workOrder.incident.zone.building.buildingId")
                .and(eq("workOrder.incident.zone.building.buildingId", buildingId))
                .and(eq("workOrder.incident.incidentId", incidentId)).and(eq("workOrder.workOrderId", workOrderId));
        if (actor.getUserRole() == TECHNICIAN) spec = spec.and(eq("workOrder.user.userId", actor.getUserId()));
        return PageResponse.of(repairs.findAll(spec, page(page, size, "repairCompletedAt", "repairId", true)).map(mapper::repair));
    }
    public RepairRecordResponse repair(UUID id) {
        access.require(ADMINISTRATOR, DISPATCHER, TECHNICIAN);
        RepairRecord repair = repairs.findById(id).orElseThrow(ApiException::notFound);
        access.work(repair.getWorkOrder()); return mapper.repair(repair);
    }
    @Transactional
    public RepairRecordResponse record(CreateRepairRecordRequest request) {
        User technician = access.require(TECHNICIAN);
        WorkOrder work = visible(request.workOrderId());
        Incident incident = incidents.lock(work.getIncident().getIncidentId());
        // The incident lock serializes workflow changes; reload work loaded before acquiring it.
        em.refresh(work);
        if (!"IN_PROGRESS".equals(work.getWorkOrderStatus()) || !"IN_PROGRESS".equals(incident.getIncidentStatus()))
            throw ApiException.conflict("WORK_NOT_IN_PROGRESS");
        // Each retry after failed verification is a new record; previous repair attempts remain unchanged.
        RepairRecord repair = new RepairRecord(request.description().strip(), clock.instant(), work);
        repair.setUser(technician);
        work.setWorkOrderStatus("COMPLETED");
        incidents.transition(incident, "AWAITING_VERIFICATION");
        return mapper.repair(repairs.saveAndFlush(repair));
    }
    @Transactional
    public RepairRecordResponse verify(UUID id, VerifyRepairRequest request) {
        User dispatcher = access.require(DISPATCHER);
        RepairRecord repair = repairs.findById(id).orElseThrow(ApiException::notFound);
        access.work(repair.getWorkOrder());
        Incident incident = incidents.lock(repair.getWorkOrder().getIncident().getIncidentId());
        em.refresh(repair);
        em.refresh(repair.getWorkOrder());
        if (repair.getRepairVerificationResult() != null || !"AWAITING_VERIFICATION".equals(incident.getIncidentStatus())
                || !"COMPLETED".equals(repair.getWorkOrder().getWorkOrderStatus()))
            throw ApiException.conflict("REPAIR_NOT_AWAITING_VERIFICATION");
        if (request.approved() && !Set.of("MANUAL", "RESIDENT_REPORT").contains(incident.getIncidentSource()))
            throw ApiException.conflict("SENSOR_VERIFICATION_UNAVAILABLE");
        repair.setRepairVerificationResult(request.approved() ? "APPROVED" : "FAILED");
        repair.setRepairVerifiedBy(dispatcher.getUserId());
        repair.setRepairVerifiedAt(clock.instant());
        if (!request.approved()) repair.getWorkOrder().setWorkOrderStatus("IN_PROGRESS");
        incidents.transition(incident, request.approved() ? "CLOSED" : "IN_PROGRESS");
        return mapper.repair(repair);
    }
}
