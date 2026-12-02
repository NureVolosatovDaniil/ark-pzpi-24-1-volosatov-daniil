package ua.nure.leaktrack.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.CreateIncidentRequest;
import ua.nure.leaktrack.dto.IncidentHistoryResponse;
import ua.nure.leaktrack.dto.IncidentResponse;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.service.IncidentService;

@RestController
@RequestMapping("/api/v1")
public class IncidentController {
    private final IncidentService incidents;
    public IncidentController(IncidentService incidents) { this.incidents = incidents; }

    @PostMapping("/incidents/{id}/rejection")
    public IncidentResponse reject(@PathVariable UUID id, @Valid @RequestBody ua.nure.leaktrack.dto.RejectIncidentRequest request) {
        return incidents.reject(id,request.reason());
    }

    @GetMapping("/incidents")
    public PageResponse<IncidentResponse> list(@RequestParam(required = false) UUID buildingId, @RequestParam(required = false) UUID zoneId, @RequestParam(required = false) String status,
            @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return incidents.list(buildingId, zoneId, status, from, to, page, size);
    }
    @GetMapping("/incidents/{id}")
    public IncidentResponse get(@PathVariable UUID id) { return incidents.get(id); }
    @PostMapping("/incidents")
    public ResponseEntity<IncidentResponse> create(@Valid @RequestBody CreateIncidentRequest request) {
        var response = incidents.create(request);
        return ResponseEntity.created(URI.create("/api/v1/incidents/" + response.id())).body(response);
    }
    @PostMapping("/incidents/{id}/confirmation")
    public IncidentResponse confirm(@PathVariable UUID id) { return incidents.confirm(id); }
    @GetMapping("/incidents/{id}/status-history")
    public PageResponse<IncidentHistoryResponse> history(@PathVariable UUID id, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return incidents.history(id, page, size);
    }
}