package ua.nure.leaktrack.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.nure.leaktrack.dto.BuildingSubscriptionResponse;
import ua.nure.leaktrack.dto.CreateBuildingSubscriptionRequest;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.SubscriptionPlanRequest;
import ua.nure.leaktrack.dto.SubscriptionPlanResponse;
import ua.nure.leaktrack.dto.UpdateBuildingSubscriptionRequest;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.Building;
import ua.nure.leaktrack.persistence.entity.BuildingSubscription;
import ua.nure.leaktrack.persistence.entity.SubscriptionPlan;
import ua.nure.leaktrack.persistence.repository.BuildingSubscriptionRepository;
import ua.nure.leaktrack.persistence.repository.SubscriptionPlanRepository;
import ua.nure.leaktrack.persistence.repository.ZoneRepository;

import static ua.nure.leaktrack.persistence.entity.UserRole.*;
import static ua.nure.leaktrack.service.QueryFilters.*;

@Service
@Transactional(readOnly = true)
public class SubscriptionService {
    private final SubscriptionPlanRepository plans;
    private final BuildingSubscriptionRepository subscriptions;
    private final ZoneRepository zones;
    private final AccessService access;
    private final ApiMapper mapper;
    private final SubscriptionPolicy policy;
    private final EntityManager em;
    private final JdbcTemplate jdbc;

    public SubscriptionService(SubscriptionPlanRepository plans, BuildingSubscriptionRepository subscriptions,
                               ZoneRepository zones, AccessService access, ApiMapper mapper,
                               SubscriptionPolicy policy, EntityManager em, JdbcTemplate jdbc) {
        this.plans = plans;
        this.subscriptions = subscriptions;
        this.zones = zones;
        this.access = access;
        this.mapper = mapper;
        this.policy = policy;
        this.em = em;
        this.jdbc = jdbc;
    }

    public PageResponse<SubscriptionPlanResponse> plans(int page, int size) {
        access.require(ADMINISTRATOR, DISPATCHER);
        return PageResponse.of(plans.findAll(page(page, size, "planName", "planId", false)).map(mapper::plan));
    }

    @Transactional
    public SubscriptionPlanResponse savePlan(UUID id, SubscriptionPlanRequest request) {
        access.require(ADMINISTRATOR);
        jdbc.execute("SELECT pg_advisory_xact_lock(184631722)");
        if (plans.exists(QueryFilters.<SubscriptionPlan>eq("planName", request.name().databaseValue())
                .and((root, query, cb) -> id == null ? cb.conjunction() : cb.notEqual(root.get("planId"), id))))
            throw ApiException.conflict("PLAN_NAME_ALREADY_EXISTS");
        SubscriptionPlan plan = id == null ? new SubscriptionPlan(request.name().databaseValue(), request.zoneLimit(), request.price())
                : plans.findById(id).orElseThrow(ApiException::notFound);
        plan.setPlanName(request.name().databaseValue());
        plan.setPlanZoneLimit(request.zoneLimit());
        plan.setPlanPrice(request.price());
        plan.setPlanFeatures(InputRules.json(request.features(), false));
        return mapper.plan(plans.saveAndFlush(plan));
    }

    public PageResponse<BuildingSubscriptionResponse> list(UUID buildingId, String status, int page, int size) {
        access.require(ADMINISTRATOR, DISPATCHER);
        if (status != null) {
            try { DomainValues.SubscriptionStatus.valueOf(status); }
            catch (IllegalArgumentException error) { throw ApiException.invalid("INVALID_STATUS"); }
        }
        return PageResponse.of(subscriptions.findAll(access.<BuildingSubscription>scope("building.buildingId")
                .and(eq("building.buildingId", buildingId)).and(eq("subscriptionStatus", status)),
                page(page, size, "subscriptionStartDate", "subscriptionId", true)).map(mapper::subscription));
    }

    public BuildingSubscriptionResponse get(UUID id) {
        access.require(ADMINISTRATOR, DISPATCHER);
        BuildingSubscription subscription = subscriptions.findById(id).orElseThrow(ApiException::notFound);
        access.building(subscription.getBuilding().getBuildingId());
        return mapper.subscription(subscription);
    }

    @Transactional
    public BuildingSubscriptionResponse create(CreateBuildingSubscriptionRequest request) {
        access.require(ADMINISTRATOR);
        Building building = lockBuilding(request.buildingId());
        validatePeriod(building.getBuildingId(), null, request.startDate(), request.endDate(), request.status().name());
        SubscriptionPlan plan = plans.findById(request.planId()).orElseThrow(ApiException::notFound);
        BuildingSubscription subscription = new BuildingSubscription(request.startDate(), request.status().name(), building, plan);
        subscription.setSubscriptionEndDate(request.endDate());
        return mapper.subscription(subscriptions.saveAndFlush(subscription));
    }

    @Transactional
    public BuildingSubscriptionResponse update(UUID id, UpdateBuildingSubscriptionRequest request) {
        access.require(ADMINISTRATOR);
        BuildingSubscription subscription = subscriptions.findById(id).orElseThrow(ApiException::notFound);
        lockBuilding(subscription.getBuilding().getBuildingId());
        em.refresh(subscription);
        if ("CANCELLED".equals(subscription.getSubscriptionStatus()) && request.status() != DomainValues.SubscriptionStatus.CANCELLED)
            throw ApiException.conflict("SUBSCRIPTION_CANCELLED");
        validatePeriod(subscription.getBuilding().getBuildingId(), id, request.startDate(), request.endDate(), request.status().name());
        subscription.setPlan(plans.findById(request.planId()).orElseThrow(ApiException::notFound));
        subscription.setSubscriptionStartDate(request.startDate());
        subscription.setSubscriptionEndDate(request.endDate());
        subscription.setSubscriptionStatus(request.status().name());
        return mapper.subscription(subscription);
    }

    @Transactional
    public void requireZoneCapacity(UUID buildingId) {
        lockBuilding(buildingId);
        var active = subscriptions.findAll(eq("building.buildingId", buildingId)).stream()
                .filter(policy::effectiveActive).toList();
        if (active.size() != 1) throw ApiException.conflict("ACTIVE_SUBSCRIPTION_REQUIRED");
        if (zones.count(eq("building.buildingId", buildingId)) >= active.getFirst().getPlan().getPlanZoneLimit())
            throw ApiException.conflict("ZONE_LIMIT_REACHED");
    }

    public void requireFeature(UUID buildingId, String feature) {
        var available=subscriptions.findAll(eq("building.buildingId",buildingId)).stream()
                .filter(subscription -> !subscription.getSubscriptionStartDate().isAfter(policy.today()))
                .sorted(java.util.Comparator.comparing(BuildingSubscription::getSubscriptionStartDate).reversed()).toList();
        if(available.isEmpty()) throw ApiException.conflict("SUBSCRIPTION_FEATURE_UNAVAILABLE");
        SubscriptionPlan plan=available.getFirst().getPlan();
        var json=tools.jackson.databind.json.JsonMapper.builder().build();
        var features=plan.getPlanFeatures()==null?null:json.readTree(plan.getPlanFeatures());
        var configured=features==null?null:features.get(feature);
        boolean enabled=configured==null ? "Extended".equals(plan.getPlanName()) : configured.isBoolean() && configured.asBoolean();
        if(!enabled) throw ApiException.forbidden();
    }

    private Building lockBuilding(UUID id) {
        Building building = em.find(Building.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (building == null) throw ApiException.notFound();
        return building;
    }

    private void validatePeriod(UUID buildingId, UUID id, LocalDate start, LocalDate end, String status) {
        if (end != null && end.isBefore(start)) throw ApiException.invalid("INVALID_SUBSCRIPTION_DATES");
        if ("ACTIVE".equals(status) && subscriptions.findAll(QueryFilters.<BuildingSubscription>eq("building.buildingId", buildingId)
                .and(eq("subscriptionStatus", "ACTIVE"))).stream()
                .anyMatch(existing -> !Objects.equals(existing.getSubscriptionId(), id)
                        && SubscriptionPolicy.overlaps(start, end, existing.getSubscriptionStartDate(), existing.getSubscriptionEndDate())))
            throw ApiException.conflict("SUBSCRIPTION_PERIOD_OVERLAP");
    }
}