package ua.nure.leaktrack.service;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;
import ua.nure.leaktrack.persistence.entity.*;
import ua.nure.leaktrack.persistence.repository.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
@SuppressWarnings("unchecked")
class IncidentAnalyticsServiceTests {
    @Test void missingOrInvertedTimestampsDoNotProduceNegativeDurations() {
        Instant start=Instant.parse("2026-01-01T00:00:00Z");
        assertThat(IncidentAnalyticsService.seconds(start,null)).isNull();
        assertThat(IncidentAnalyticsService.seconds(start,start.minusSeconds(1))).isNull();
        assertThat(IncidentAnalyticsService.seconds(start,start.plusSeconds(90))).isEqualTo(90L);
    }
    @Test void countsPercentagesAndResponseTimesUseOnlyAvailableTimestamps() {
        var incidents=mock(IncidentRepository.class);var work=mock(WorkOrderRepository.class);var access=mock(AccessService.class);
        var subscriptions=mock(SubscriptionService.class);
        var service=new IncidentAnalyticsService(incidents,work,mock(DetectionEvidenceRepository.class),access,mock(IncidentService.class),subscriptions);
        var zone=new Zone("Synthetic",null);UUID zoneId=UUID.randomUUID();ReflectionTestUtils.setField(zone,"zoneId",zoneId);
        Instant now=Instant.parse("2026-01-01T00:00:00Z");
        Incident closed=new Incident("CLOSED","MANUAL",zone);UUID id=UUID.randomUUID();ReflectionTestUtils.setField(closed,"incidentId",id);
        closed.setIncidentCreatedAt(now);closed.setIncidentConfirmedAt(now.plusSeconds(10));closed.setIncidentClosedAt(now.plusSeconds(120));
        Incident active=new Incident("NEW","MANUAL",zone);active.setIncidentCreatedAt(now);
        Incident rejected=new Incident("REJECTED","MANUAL",zone);rejected.setIncidentCreatedAt(now);
        var order=new WorkOrder("COMPLETED",now,closed,null);order.setWorkStartedAt(now.plusSeconds(30));
        when(incidents.findAll(any(Specification.class))).thenReturn(List.of(closed,active,rejected));
        when(work.findAll(any(Specification.class))).thenReturn(List.of(order));
        UUID buildingId=UUID.randomUUID();var summary=service.summary(buildingId,null,null);
        assertThat(summary.total()).isEqualTo(3);assertThat(summary.active()).isEqualTo(1);assertThat(summary.resolved()).isEqualTo(1);
        assertThat(summary.resolvedPercent()).isCloseTo(100.0/3,within(0.0001));
        assertThat(summary.averageResolutionSeconds()).isEqualTo(120.0);assertThat(summary.byZone().get(zoneId)).isEqualTo(3L);
        assertThat(summary.responseTimes().getFirst().confirmationSeconds()).isEqualTo(10L);
        assertThat(summary.responseTimes().getFirst().workStartSeconds()).isEqualTo(30L);
        verify(access).building(buildingId);verify(subscriptions).requireFeature(buildingId,"responseTimeSummaries");
    }
    @Test void emptyDatasetHasZeroPercentageAndNoAverage() {
        var incidents=mock(IncidentRepository.class);var work=mock(WorkOrderRepository.class);
        when(incidents.findAll(any(Specification.class))).thenReturn(List.of());when(work.findAll(any(Specification.class))).thenReturn(List.of());
        var service=new IncidentAnalyticsService(incidents,work,mock(DetectionEvidenceRepository.class),mock(AccessService.class),
                mock(IncidentService.class),mock(SubscriptionService.class));
        var summary=service.summary(UUID.randomUUID(),null,null);
        assertThat(summary.total()).isZero();assertThat(summary.resolvedPercent()).isZero();assertThat(summary.averageResolutionSeconds()).isNull();
    }
    @Test void invalidTimeRangeIsRejectedBeforeQueryingRecords() {
        var incidents=mock(IncidentRepository.class);var service=new IncidentAnalyticsService(incidents,mock(WorkOrderRepository.class),
                mock(DetectionEvidenceRepository.class),mock(AccessService.class),mock(IncidentService.class),mock(SubscriptionService.class));
        Instant now=Instant.now();
        assertThatThrownBy(()->service.summary(UUID.randomUUID(),now,now)).isInstanceOf(ua.nure.leaktrack.exception.ApiException.class);
        verifyNoInteractions(incidents);
    }
}
