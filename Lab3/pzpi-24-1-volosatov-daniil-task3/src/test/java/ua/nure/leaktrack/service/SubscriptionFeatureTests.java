package ua.nure.leaktrack.service;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;
import ua.nure.leaktrack.persistence.entity.*;
import ua.nure.leaktrack.persistence.repository.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
@SuppressWarnings("unchecked")
class SubscriptionFeatureTests {
    @Test void extendedDefaultsAndExplicitFlagsAreEnforcedEvenForHistoricalAccess() {
        var subscriptions=mock(BuildingSubscriptionRepository.class);
        var clock=Clock.fixed(Instant.parse("2026-11-27T12:00:00Z"),ZoneOffset.UTC);
        var service=new SubscriptionService(mock(SubscriptionPlanRepository.class),subscriptions,mock(ZoneRepository.class),
                mock(AccessService.class),mock(ApiMapper.class),new SubscriptionPolicy(clock,ZoneOffset.UTC),null,null);
        var plan=new SubscriptionPlan("Extended",3,BigDecimal.ZERO);
        var subscription=new BuildingSubscription(LocalDate.of(2026,1,1),"ACTIVE",null,plan);
        subscription.setSubscriptionEndDate(LocalDate.of(2026,2,1));
        when(subscriptions.findAll(any(Specification.class))).thenReturn(List.of(subscription));
        UUID buildingId=UUID.randomUUID();
        assertThatCode(()->service.requireFeature(buildingId,"responseTimeSummaries")).doesNotThrowAnyException();
        plan.setPlanFeatures("{\"responseTimeSummaries\":false}");
        assertThatThrownBy(()->service.requireFeature(buildingId,"responseTimeSummaries")).isInstanceOf(ua.nure.leaktrack.exception.ApiException.class);
        plan.setPlanName("Basic");plan.setPlanFeatures("{\"responseTimeSummaries\":true}");
        assertThatCode(()->service.requireFeature(buildingId,"responseTimeSummaries")).doesNotThrowAnyException();
    }
    @Test void futureSubscriptionsDoNotGrantCurrentFeatures() {
        var subscriptions=mock(BuildingSubscriptionRepository.class);var clock=Clock.fixed(Instant.parse("2026-11-27T12:00:00Z"),ZoneOffset.UTC);
        var service=new SubscriptionService(mock(SubscriptionPlanRepository.class),subscriptions,mock(ZoneRepository.class),
                mock(AccessService.class),mock(ApiMapper.class),new SubscriptionPolicy(clock,ZoneOffset.UTC),null,null);
        var subscription=new BuildingSubscription(LocalDate.of(2027,1,1),"ACTIVE",null,new SubscriptionPlan("Extended",3,BigDecimal.ZERO));
        when(subscriptions.findAll(any(Specification.class))).thenReturn(List.of(subscription));
        assertThatThrownBy(()->service.requireFeature(UUID.randomUUID(),"responseTimeSummaries"))
                .isInstanceOf(ua.nure.leaktrack.exception.ApiException.class).extracting("code").isEqualTo("SUBSCRIPTION_FEATURE_UNAVAILABLE");
    }
}
