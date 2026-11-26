package ua.nure.leaktrack;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import ua.nure.leaktrack.persistence.entity.BuildingSubscription;
import ua.nure.leaktrack.service.SubscriptionPolicy;

import static org.assertj.core.api.Assertions.assertThat;

class SubscriptionPolicyTests {
    private final Clock clock = Clock.fixed(Instant.parse("2026-01-01T23:30:00Z"), ZoneOffset.UTC);

    @Test
    void applicationTimezoneDeterminesInclusiveSubscriptionDates() {
        var subscription = new BuildingSubscription(LocalDate.of(2026, 1, 2), "ACTIVE", null, null);
        subscription.setSubscriptionEndDate(LocalDate.of(2026, 1, 2));
        assertThat(new SubscriptionPolicy(clock, ZoneId.of("Europe/Berlin")).effectiveActive(subscription)).isTrue();
        assertThat(new SubscriptionPolicy(clock, ZoneOffset.UTC).effectiveActive(subscription)).isFalse();
    }

    @Test
    void storedStatusAndEffectiveActivityRemainDistinct() {
        var policy = new SubscriptionPolicy(clock, ZoneOffset.UTC);
        var expired = new BuildingSubscription(LocalDate.of(2025, 1, 1), "ACTIVE", null, null);
        expired.setSubscriptionEndDate(LocalDate.of(2025, 12, 31));
        assertThat(policy.effectiveActive(expired)).isFalse();
        assertThat(expired.getSubscriptionStatus()).isEqualTo("ACTIVE");
        expired.setSubscriptionEndDate(null);
        assertThat(policy.effectiveActive(expired)).isTrue();
        expired.setSubscriptionStatus("CANCELLED");
        assertThat(policy.effectiveActive(expired)).isFalse();
    }

    @Test
    void subscriptionPeriodsOverlapOnSharedInclusiveBoundary() {
        var day = LocalDate.of(2026, 1, 1);
        assertThat(SubscriptionPolicy.overlaps(day, day.plusDays(1), day.plusDays(1), null)).isTrue();
        assertThat(SubscriptionPolicy.overlaps(day, day.plusDays(1), day.plusDays(2), null)).isFalse();
    }
}