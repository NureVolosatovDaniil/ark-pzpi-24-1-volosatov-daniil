package ua.nure.leaktrack.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.stereotype.Component;
import ua.nure.leaktrack.persistence.entity.BuildingSubscription;

@Component
public class SubscriptionPolicy {
    private final Clock clock;
    private final ZoneId zone;
    public SubscriptionPolicy(Clock clock, ZoneId applicationZone) { this.clock = clock;
        this.zone = applicationZone; }

    public LocalDate today() { return LocalDate.now(clock.withZone(zone)); }

    public boolean effectiveActive(BuildingSubscription subscription) {
        LocalDate today = LocalDate.now(clock.withZone(zone));
        return "ACTIVE".equals(subscription.getSubscriptionStatus())
                && !subscription.getSubscriptionStartDate().isAfter(today)
                && (subscription.getSubscriptionEndDate() == null
                    || !subscription.getSubscriptionEndDate().isBefore(today));
    }

    public static boolean overlaps(LocalDate start, LocalDate end, LocalDate otherStart, LocalDate otherEnd) {
        return (end == null || !end.isBefore(otherStart)) && (otherEnd == null || !otherEnd.isBefore(start));
    }
}