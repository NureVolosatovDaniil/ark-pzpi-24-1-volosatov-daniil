package ua.nure.leaktrack.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.nure.leaktrack.dto.CreateDetectionRuleRequest;
import ua.nure.leaktrack.dto.CreateDeviceRequest;
import ua.nure.leaktrack.dto.CreateSensorReadingRequest;
import ua.nure.leaktrack.dto.DetectionRuleResponse;
import ua.nure.leaktrack.dto.DeviceResponse;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.SensorReadingResponse;
import ua.nure.leaktrack.dto.UpdateDetectionRuleRequest;
import ua.nure.leaktrack.dto.UpdateDeviceRequest;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.DetectionRule;
import ua.nure.leaktrack.persistence.entity.Device;
import ua.nure.leaktrack.persistence.entity.SensorReading;
import ua.nure.leaktrack.persistence.entity.Zone;
import ua.nure.leaktrack.persistence.repository.DetectionRuleRepository;
import ua.nure.leaktrack.persistence.repository.DeviceRepository;
import ua.nure.leaktrack.persistence.repository.SensorReadingRepository;
import ua.nure.leaktrack.persistence.repository.ZoneRepository;
import ua.nure.leaktrack.service.DomainValues.DeviceStatus;

import static ua.nure.leaktrack.persistence.entity.UserRole.*;
import static ua.nure.leaktrack.service.QueryFilters.*;

@Service
@Transactional(readOnly = true)
public class MonitoringService {
    private final DeviceRepository devices;
    private final ZoneRepository zones;
    private final DetectionRuleRepository rules;
    private final SensorReadingRepository readings;
    private final AccessService access;
    private final ApiMapper mapper;
    private final EntityManager em;
    private final Clock clock;
    private final DetectionService detection;
    public MonitoringService(DeviceRepository devices, ZoneRepository zones, DetectionRuleRepository rules,
                             SensorReadingRepository readings, AccessService access, ApiMapper mapper, EntityManager em, Clock clock, DetectionService detection) {
        this.devices = devices;
        this.zones = zones;
        this.rules = rules;
        this.readings = readings;
        this.access = access;
        this.mapper = mapper;
        this.em = em;
        this.clock = clock;
        this.detection = detection;
    }
    public PageResponse<DeviceResponse> devices(UUID buildingId, UUID zoneId, DeviceStatus status, int page, int size) {
        access.require(ADMINISTRATOR, DISPATCHER, TECHNICIAN);
        return PageResponse.of(devices.findAll(access.<Device>scope("zone.building.buildingId")
                .and(eq("zone.building.buildingId", buildingId)).and(eq("zone.zoneId", zoneId))
                .and(eq("deviceStatus", status == null ? null : status.name())),
                page(page, size, "deviceIdentifier", "deviceId", false)).map(mapper::device));
    }
    public DeviceResponse device(UUID id) {
        access.require(ADMINISTRATOR, DISPATCHER, TECHNICIAN);
        return mapper.device(visibleDevice(id));
    }
    @Transactional
    public DeviceResponse createDevice(CreateDeviceRequest request) {
        access.require(ADMINISTRATOR);
        if (devices.findByDeviceIdentifier(request.identifier().strip()).isPresent())
            throw ApiException.conflict("DEVICE_IDENTIFIER_ALREADY_EXISTS");
        Zone zone = zones.findById(request.zoneId()).orElseThrow(ApiException::notFound);
        return mapper.device(devices.saveAndFlush(new Device(request.identifier().strip(), "ACTIVE", zone)));
    }
    @Transactional
    public DeviceResponse updateDevice(UUID id, UpdateDeviceRequest request) {
        access.require(ADMINISTRATOR);
        Device device = em.find(Device.class, id);
        if (device != null) {
            em.find(Zone.class, device.getZone().getZoneId(), LockModeType.PESSIMISTIC_WRITE);
            em.refresh(device, LockModeType.PESSIMISTIC_WRITE);
        }
        if (device == null) throw ApiException.notFound();
        device.setDeviceStatus(request.status().name());
        return mapper.device(device);
    }
    public PageResponse<DetectionRuleResponse> rules(UUID buildingId, UUID zoneId, int page, int size) {
        access.require(ADMINISTRATOR, DISPATCHER);
        return PageResponse.of(rules.findAll(access.<DetectionRule>scope("zone.building.buildingId")
                .and(eq("zone.building.buildingId", buildingId)).and(eq("zone.zoneId", zoneId)),
                page(page, size, "ruleParameter", "ruleId", false)).map(mapper::rule));
    }
    public DetectionRuleResponse rule(UUID id) {
        access.require(ADMINISTRATOR, DISPATCHER);
        DetectionRule rule = rules.findById(id).orElseThrow(ApiException::notFound);
        access.building(rule.getZone().getBuilding().getBuildingId());
        return mapper.rule(rule);
    }
    @Transactional
    public DetectionRuleResponse createRule(CreateDetectionRuleRequest request) {
        access.require(ADMINISTRATOR);
        InputRules.rule(request.parameter(), request.operator(), request.threshold());
        DetectionRule rule = new DetectionRule(request.parameter().name(), request.operator().name(), request.threshold(),
                zones.findById(request.zoneId()).orElseThrow(ApiException::notFound));
        em.find(Zone.class, request.zoneId(), LockModeType.PESSIMISTIC_WRITE);
        rule.setRuleEnabled(request.enabled());
        return mapper.rule(rules.saveAndFlush(rule));
    }
    @Transactional
    public DetectionRuleResponse updateRule(UUID id, UpdateDetectionRuleRequest request) {
        access.require(ADMINISTRATOR);
        InputRules.rule(request.parameter(), request.operator(), request.threshold());
        DetectionRule rule = rules.findById(id).orElseThrow(ApiException::notFound);
        em.find(Zone.class, rule.getZone().getZoneId(), LockModeType.PESSIMISTIC_WRITE);
        em.refresh(rule);
        rule.setRuleParameter(request.parameter().name()); rule.setRuleOperator(request.operator().name());
        rule.setRuleThreshold(request.threshold()); rule.setRuleEnabled(request.enabled());
        return mapper.rule(rule);
    }

    public record ReadingResult(SensorReadingResponse reading, boolean created) { }

    @Transactional
    public ReadingResult ingest(UUID deviceId, CreateSensorReadingRequest request) {
        access.require(ADMINISTRATOR);
        return ingestValidated(deviceId, request);
    }

    ReadingResult ingestValidated(UUID deviceId, CreateSensorReadingRequest request) {
        if (request.leakSignal() == null && request.humidity() == null && request.waterLevel() == null && request.flowRate() == null)
            throw ApiException.invalid("MEASUREMENT_REQUIRED");
        // Serialize retries and last-seen updates for this device before checking its unique event key.
        Device device = em.find(Device.class, deviceId);
        if (device != null) {
            em.find(Zone.class, device.getZone().getZoneId(), LockModeType.PESSIMISTIC_WRITE);
            em.refresh(device, LockModeType.PESSIMISTIC_WRITE);
        }
        if (device == null) throw ApiException.notFound();
        // Compare retries at PostgreSQL timestamp precision; decimal scale does not change a measurement.
        Instant measuredAt = request.measuredAt().truncatedTo(ChronoUnit.MICROS);
        var existing = readings.findByDevice_DeviceIdAndEventIdentifier(deviceId, request.eventIdentifier());
        if (existing.isPresent()) {
            SensorReading value = existing.get();
            if (!value.getMeasuredAt().equals(measuredAt)
                    || !Objects.equals(value.getLeakSignal(), request.leakSignal())
                    || !same(value.getHumidity(), request.humidity())
                    || !same(value.getWaterLevel(), request.waterLevel())
                    || !same(value.getFlowRate(), request.flowRate()))
                throw ApiException.conflict("EVENT_PAYLOAD_CONFLICT");
            device.setLastSeenAt(clock.instant());
            return new ReadingResult(mapper.reading(value), false);
        }
        if (!"ACTIVE".equals(device.getDeviceStatus())) throw ApiException.conflict("DEVICE_INACTIVE");
        SensorReading reading = new SensorReading(request.eventIdentifier(), measuredAt, device);
        reading.setLeakSignal(request.leakSignal()); reading.setHumidity(request.humidity());
        reading.setWaterLevel(request.waterLevel()); reading.setFlowRate(request.flowRate());
        device.setLastSeenAt(clock.instant());
        readings.saveAndFlush(reading);
        detection.process(reading);
        return new ReadingResult(mapper.reading(reading), true);
    }

    public PageResponse<SensorReadingResponse> readings(UUID deviceId, Instant from, Instant to, int page, int size) {
        access.require(ADMINISTRATOR, DISPATCHER, TECHNICIAN);
        visibleDevice(deviceId);
        return PageResponse.of(readings.findAll(QueryFilters.<SensorReading>eq("device.deviceId", deviceId)
                .and(range("measuredAt", from, to)), page(page, size, "measuredAt", "readingId", true)).map(mapper::reading));
    }
    public SensorReadingResponse reading(UUID id) {
        access.require(ADMINISTRATOR, DISPATCHER, TECHNICIAN);
        SensorReading reading = readings.findById(id).orElseThrow(ApiException::notFound);
        access.building(reading.getDevice().getZone().getBuilding().getBuildingId());
        return mapper.reading(reading);
    }
    private Device visibleDevice(UUID id) {
        Device device = devices.findById(id).orElseThrow(ApiException::notFound);
        access.building(device.getZone().getBuilding().getBuildingId());
        return device;
    }
    private boolean same(BigDecimal first, BigDecimal second) {
        return first == null ? second == null : second != null && first.compareTo(second) == 0;
    }
}
