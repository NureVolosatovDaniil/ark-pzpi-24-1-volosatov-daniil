package ua.nure.leaktrack.service;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import ua.nure.leaktrack.dto.ReviewResidentReportRequest;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.Building;
import ua.nure.leaktrack.persistence.entity.Incident;
import ua.nure.leaktrack.persistence.entity.ResidentReport;
import ua.nure.leaktrack.persistence.entity.Zone;
import ua.nure.leaktrack.persistence.repository.ResidentReportRepository;
import ua.nure.leaktrack.persistence.repository.ZoneRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static ua.nure.leaktrack.persistence.entity.UserRole.DISPATCHER;

@ExtendWith(MockitoExtension.class)
class ResidentReportServiceTests {
    @Mock private ResidentReportRepository reports;
    @Mock private ZoneRepository zones;
    @Mock private AccessService access;
    @Mock private IncidentService incidents;
    @Mock private ApiMapper mapper;
    @Mock private EntityManager em;
    private ResidentReportService service;
    private ResidentReport report;
    private Incident originalIncident;
    private UUID reportId;

    @BeforeEach
    void fixture() {
        service = new ResidentReportService(reports, zones, access, incidents, mapper, em);
        Building building = new Building("Synthetic", "Synthetic address");
        ReflectionTestUtils.setField(building, "buildingId", UUID.randomUUID());
        Zone zone = new Zone("Synthetic", building);
        originalIncident = new Incident("NEW", "RESIDENT_REPORT", zone);
        report = new ResidentReport("Synthetic report", "LINKED", null, zone);
        report.setIncident(originalIncident);
        reportId = UUID.randomUUID();
    }

    @Test
    void reviewedReportCannotCreateAnotherIncident() {
        when(reports.findById(reportId)).thenReturn(Optional.of(report));

        assertThatThrownBy(() -> service.review(reportId, new ReviewResidentReportRequest(null)))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("REPORT_ALREADY_REVIEWED");

        assertThat(report.getIncident()).isSameAs(originalIncident);
        assertThat(report.getReportStatus()).isEqualTo("LINKED");
        verify(access).require(DISPATCHER);
        verifyNoInteractions(incidents, mapper);
    }

    @Test
    void existingIncidentAssociationPreventsRelinkingEvenIfStatusIsNew() {
        report.setReportStatus("NEW");
        when(reports.findById(reportId)).thenReturn(Optional.of(report));

        assertThatThrownBy(() -> service.review(reportId, new ReviewResidentReportRequest(UUID.randomUUID())))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("REPORT_ALREADY_REVIEWED");

        assertThat(report.getIncident()).isSameAs(originalIncident);
        verifyNoInteractions(incidents, mapper);
    }

    @Test
    void unauthorizedReviewIsRejectedBeforeLoadingOrLockingTheReport() {
        when(access.require(DISPATCHER)).thenThrow(ApiException.forbidden());

        assertThatThrownBy(() -> service.review(reportId, new ReviewResidentReportRequest(null)))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("ACCESS_DENIED");

        verifyNoInteractions(reports, em, incidents, mapper);
    }
}