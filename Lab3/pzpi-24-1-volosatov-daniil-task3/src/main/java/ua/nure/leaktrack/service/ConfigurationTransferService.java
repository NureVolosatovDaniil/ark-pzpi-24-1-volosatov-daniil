package ua.nure.leaktrack.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.nure.leaktrack.dto.*;
import ua.nure.leaktrack.dto.BuildingConfiguration.*;
import ua.nure.leaktrack.persistence.entity.*;
import ua.nure.leaktrack.persistence.repository.*;
import ua.nure.leaktrack.exception.ApiException;
import static ua.nure.leaktrack.persistence.entity.UserRole.ADMINISTRATOR;
import static ua.nure.leaktrack.service.QueryFilters.*;

@Service
@Transactional(readOnly=true)
public class ConfigurationTransferService {
    private final AccessService access;
    private final EntityManager em;
    private final ZoneRepository zones;
    private final DeviceRepository devices;
    private final DetectionRuleRepository rules;
    public ConfigurationTransferService(AccessService access,EntityManager em,ZoneRepository zones,
            DeviceRepository devices,DetectionRuleRepository rules) {
        this.access=access;this.em=em;this.zones=zones;this.devices=devices;this.rules=rules;
    }
    public BuildingConfiguration export(UUID id) {
        access.require(ADMINISTRATOR);
        Building building=em.find(Building.class,id);
        if(building==null) throw ApiException.notFound();
        var values=zones.findAll(eq("building.buildingId",id)).stream().map(zone -> new ZoneConfiguration(zone.getZoneId(),
                zone.getZoneName(),zone.getZoneDescription(),devices.findAll(eq("zone.zoneId",zone.getZoneId())).stream()
                .map(device -> new DeviceConfiguration(device.getDeviceId(),DomainValues.DeviceStatus.valueOf(device.getDeviceStatus()))).toList(),
                rules.findAll(eq("zone.zoneId",zone.getZoneId())).stream().map(rule -> new RuleConfiguration(rule.getRuleId(),
                new UpdateDetectionRuleRequest(DomainValues.RuleParameter.valueOf(rule.getRuleParameter()),
                        DomainValues.RuleOperator.valueOf(rule.getRuleOperator()),rule.getRuleThreshold(),rule.getRuleEnabled()))).toList())).toList();
        return new BuildingConfiguration(id,building.getBuildingName(),building.getBuildingAddress(),values);
    }
    @Transactional
    public BuildingConfiguration apply(BuildingConfiguration document) {
        access.require(ADMINISTRATOR);
        Building building=em.find(Building.class,document.id(),LockModeType.PESSIMISTIC_WRITE);
        if(building==null) throw ApiException.notFound();
        building.setBuildingName(document.name().strip());building.setBuildingAddress(document.address().strip());
        var zoneIds=new java.util.HashSet<UUID>();
        for(ZoneConfiguration item:document.zones()) {
            if(!zoneIds.add(item.id())) throw ApiException.invalid("DUPLICATE_IMPORT_RESOURCE");
            Zone zone=em.find(Zone.class,item.id(),LockModeType.PESSIMISTIC_WRITE);
            if(zone==null || !zone.getBuilding().getBuildingId().equals(document.id())) throw ApiException.invalid("IMPORT_SCOPE_MISMATCH");
            zone.setZoneName(item.name().strip());zone.setZoneDescription(item.description());
            var deviceIds=new java.util.HashSet<UUID>();
            for(DeviceConfiguration value:item.devices()) {
                if(!deviceIds.add(value.id())) throw ApiException.invalid("DUPLICATE_IMPORT_RESOURCE");
                Device device=em.find(Device.class,value.id(),LockModeType.PESSIMISTIC_WRITE);
                if(device==null || !device.getZone().getZoneId().equals(item.id())) throw ApiException.invalid("IMPORT_SCOPE_MISMATCH");
                device.setDeviceStatus(value.status().name());
            }
            var ruleIds=new java.util.HashSet<UUID>();
            for(RuleConfiguration value:item.rules()) {
                if(!ruleIds.add(value.id())) throw ApiException.invalid("DUPLICATE_IMPORT_RESOURCE");
                DetectionRule rule=em.find(DetectionRule.class,value.id());
                if(rule==null || !rule.getZone().getZoneId().equals(item.id())) throw ApiException.invalid("IMPORT_SCOPE_MISMATCH");
                var setting=value.settings();InputRules.rule(setting.parameter(),setting.operator(),setting.threshold());
                rule.setRuleParameter(setting.parameter().name());rule.setRuleOperator(setting.operator().name());
                rule.setRuleThreshold(setting.threshold());rule.setRuleEnabled(setting.enabled());
            }
        }
        em.flush();return export(document.id());
    }
}
