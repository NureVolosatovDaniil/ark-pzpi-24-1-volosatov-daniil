package ua.nure.leaktrack;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.*;
import ua.nure.leaktrack.persistence.repository.IncidentStatusHistoryRepository;
import ua.nure.leaktrack.service.AccessService;
import ua.nure.leaktrack.service.IncidentService;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class IncidentTransitionTests {
    @Test
    void manualLifecycleRecordsActorAndRetainsFailedVerificationTransition() {
        AccessService access = mock(AccessService.class);
        User actor = new User("Synthetic", "synthetic@example.invalid", "synthetic", UserRole.DISPATCHER, "ACTIVE");
        when(access.current()).thenReturn(actor);
        var history = mock(IncidentStatusHistoryRepository.class);
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        var service = new IncidentService(null, null, history, access, null, null, Clock.fixed(now, ZoneOffset.UTC));
        Incident incident = new Incident("NEW", "MANUAL", null);
        for (String next : new String[]{"CONFIRMED", "IN_PROGRESS", "AWAITING_VERIFICATION",
                "IN_PROGRESS", "AWAITING_VERIFICATION", "CLOSED"}) service.transition(incident, next);
        assertThat(incident.getIncidentStatus()).isEqualTo("CLOSED");
        assertThat(incident.getIncidentClosedAt()).isEqualTo(now);
        verify(history, times(6)).save(any(IncidentStatusHistory.class));
    }

    @Test
    void closedAndSkippedTransitionsAreRejectedWithoutHistoryWrites() {
        var access = mock(AccessService.class);
        var history = mock(IncidentStatusHistoryRepository.class);
        var service = new IncidentService(null, null, history, access, null, null, Clock.systemUTC());
        assertThatThrownBy(() -> service.transition(new Incident("NEW", "MANUAL", null), "CLOSED"))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("INVALID_INCIDENT_TRANSITION");
        assertThatThrownBy(() -> service.transition(new Incident("CLOSED", "MANUAL", null), "IN_PROGRESS"))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(history);
    }
}