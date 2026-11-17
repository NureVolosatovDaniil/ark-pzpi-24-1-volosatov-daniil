package ua.nure.leaktrack.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.CreateDetectionRuleRequest;
import ua.nure.leaktrack.dto.DetectionRuleResponse;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.UpdateDetectionRuleRequest;
import ua.nure.leaktrack.service.MonitoringService;

@RestController
@RequestMapping("/api/v1")
public class DetectionRuleController {
    private final MonitoringService monitoring;
    public DetectionRuleController(MonitoringService monitoring) { this.monitoring = monitoring; }

    @GetMapping("/detection-rules")
    public PageResponse<DetectionRuleResponse> list(@RequestParam(required = false) UUID buildingId, @RequestParam(required = false) UUID zoneId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return monitoring.rules(buildingId, zoneId, page, size);
    }
    @GetMapping("/detection-rules/{id}")
    public DetectionRuleResponse get(@PathVariable UUID id) { return monitoring.rule(id); }
    @PostMapping("/detection-rules")
    public ResponseEntity<DetectionRuleResponse> create(@Valid @RequestBody CreateDetectionRuleRequest request) {
        var response = monitoring.createRule(request);
        return ResponseEntity.created(URI.create("/api/v1/detection-rules/" + response.id())).body(response);
    }
    @PutMapping("/detection-rules/{id}")
    public DetectionRuleResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateDetectionRuleRequest request) {
        return monitoring.updateRule(id, request);
    }
}