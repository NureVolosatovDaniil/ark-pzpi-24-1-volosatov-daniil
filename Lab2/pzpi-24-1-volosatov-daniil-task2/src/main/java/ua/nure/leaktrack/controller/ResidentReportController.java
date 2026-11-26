package ua.nure.leaktrack.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.CreateResidentReportRequest;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.ResidentReportResponse;
import ua.nure.leaktrack.dto.ReviewResidentReportRequest;
import ua.nure.leaktrack.service.ResidentReportService;

@RestController
@RequestMapping("/api/v1")
public class ResidentReportController {
    private final ResidentReportService reports;
    public ResidentReportController(ResidentReportService reports) { this.reports = reports; }

    @GetMapping("/resident-reports")
    public PageResponse<ResidentReportResponse> list(@RequestParam(required = false) UUID buildingId, @RequestParam(required = false) UUID zoneId, @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID incidentId, @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return reports.list(buildingId, zoneId, status, incidentId, from, to, page, size);
    }
    @GetMapping("/resident-reports/{id}")
    public ResidentReportResponse get(@PathVariable UUID id) { return reports.get(id); }
    @PostMapping("/resident-reports")
    public ResponseEntity<ResidentReportResponse> create(@Valid @RequestBody CreateResidentReportRequest request) {
        var response = reports.create(request);
        return ResponseEntity.created(URI.create("/api/v1/resident-reports/" + response.id())).body(response);
    }
    @PostMapping("/resident-reports/{id}/review")
    public ResidentReportResponse review(@PathVariable UUID id, @Valid @RequestBody ReviewResidentReportRequest request) {
        return reports.review(id, request);
    }
}