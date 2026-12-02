package ua.nure.leaktrack.service;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;
import ua.nure.leaktrack.persistence.entity.*;
import ua.nure.leaktrack.persistence.repository.*;
import ua.nure.leaktrack.exception.ApiException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("unchecked")
class DetectionServiceTests {
    @Mock IncidentRepository incidents; @Mock IncidentStatusHistoryRepository history;
    @Mock DetectionEvidenceRepository evidence; @Mock DetectionRuleRepository rules;
    @Mock DeviceRepository devices; @Mock SensorReadingRepository readings; @Mock EntityManager em;
    DetectionService service; Zone zone; Device device; SensorReading reading; Incident incident;
    Instant now=Instant.parse("2026-11-27T12:00:00Z");
    @BeforeEach void fixture() {
        service=new DetectionService(incidents,history,evidence,rules,devices,readings,new DetectionEvaluator(),em,
                Clock.fixed(now,ZoneOffset.UTC),Duration.ofMinutes(5));
        zone=new Zone("Synthetic",new Building("Synthetic","Synthetic"));
        ReflectionTestUtils.setField(zone,"zoneId",UUID.randomUUID());
        device=new Device("Synthetic","ACTIVE",zone);ReflectionTestUtils.setField(device,"deviceId",UUID.randomUUID());
        reading=new SensorReading("event",now.minusSeconds(1),device);reading.setLeakSignal(true);
        incident=new Incident("NEW","SENSOR",zone);ReflectionTestUtils.setField(incident,"incidentId",UUID.randomUUID());
    }
    void configured() {when(rules.findAll(any(Specification.class))).thenReturn(List.of(new DetectionRule("LEAK_SIGNAL","EQ",BigDecimal.ONE,zone)));}
    @Test void normalDataDoesNotWriteIncidentsOrEvidence() {
        configured();reading.setLeakSignal(false);service.process(reading);
        verifyNoInteractions(incidents,history,evidence);
    }
    @Test void qualifyingReadingCreatesIncidentHistoryAndEvidence() {
        configured();when(history.findAll(any(Specification.class),any(Pageable.class))).thenReturn(Page.empty());
        when(incidents.findAll(any(Specification.class),any(Pageable.class))).thenReturn(Page.empty());
        when(incidents.saveAndFlush(any())).thenReturn(incident);
        service.process(reading);
        verify(history).save(argThat(value->"NEW".equals(value.getHistoryNewStatus()) && value.getUser()==null));
        verify(evidence).save(argThat(value->value.getReading()==reading && value.getIncident()==incident
                && value.getDetectionReason().contains("LEAK_SIGNAL EQ 1")));
    }
    @Test void repeatedLeakJoinsLockedActiveIncident() {
        configured();when(history.findAll(any(Specification.class),any(Pageable.class))).thenReturn(Page.empty());
        when(incidents.findAll(any(Specification.class),any(Pageable.class))).thenReturn(new PageImpl<>(List.of(incident)));
        service.process(reading);
        verify(em).refresh(incident,LockModeType.PESSIMISTIC_WRITE);verify(incidents,never()).saveAndFlush(any());verify(evidence).save(any());
    }
    @Test void delayedEventCannotReopenOrJoinAnIncidentAfterItsTerminalBoundary() {
        configured();var terminal=new IncidentStatusHistory(now,"CLOSED",incident);
        when(history.findAll(any(Specification.class),any(Pageable.class))).thenReturn(new PageImpl<>(List.of(terminal)));
        service.process(reading);verifyNoInteractions(incidents,evidence);
    }
    RepairRecord repair() {return new RepairRecord("Synthetic repair",now.minusSeconds(60),new WorkOrder("COMPLETED",now.minusSeconds(120),incident,null));}
    @Test void closureRequiresPostRepairFreshCompleteNormalReadings() {
        configured();when(devices.findAll(any(Specification.class))).thenReturn(List.of(device));
        when(readings.findAll(any(Specification.class),any(Pageable.class))).thenReturn(new PageImpl<>(List.of(reading)));
        assertThatThrownBy(()->service.requireNormalReadings(repair())).isInstanceOf(ApiException.class);
        reading.setLeakSignal(false);assertThatCode(()->service.requireNormalReadings(repair())).doesNotThrowAnyException();
        reading.setMeasuredAt(now.minusSeconds(61));assertThatThrownBy(()->service.requireNormalReadings(repair())).isInstanceOf(ApiException.class);
        reading.setMeasuredAt(now.minusSeconds(301));assertThatThrownBy(()->service.requireNormalReadings(repair())).isInstanceOf(ApiException.class);
        reading.setMeasuredAt(now);reading.setLeakSignal(null);assertThatThrownBy(()->service.requireNormalReadings(repair())).isInstanceOf(ApiException.class);
    }
    @Test void conflictingEventsAtTheLatestTimestampCannotBeUsedToApproveClosure() {
        configured();reading.setLeakSignal(false);
        var conflict=new SensorReading("conflict",reading.getMeasuredAt(),device);conflict.setLeakSignal(true);
        when(devices.findAll(any(Specification.class))).thenReturn(List.of(device));
        when(readings.findAll(any(Specification.class),any(Pageable.class))).thenReturn(new PageImpl<>(List.of(reading)));
        when(readings.findAll(any(Specification.class))).thenReturn(List.of(reading,conflict));
        assertThatThrownBy(()->service.requireNormalReadings(repair())).isInstanceOf(ApiException.class);
    }
    @Test void noActiveDevicePreventsSensorClosure() {
        configured();when(devices.findAll(any(Specification.class))).thenReturn(List.of());
        assertThatThrownBy(()->service.requireNormalReadings(repair())).isInstanceOf(ApiException.class);
    }
    @Test void manualIncidentWithSensorEvidenceAlsoRequiresNormalReadings() {
        incident.setIncidentSource("MANUAL");when(evidence.exists(any(Specification.class))).thenReturn(true);
        configured();when(devices.findAll(any(Specification.class))).thenReturn(List.of());
        assertThatThrownBy(()->service.requireNormalReadings(repair())).isInstanceOf(ApiException.class);
    }
}
