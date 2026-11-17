package ua.nure.leaktrack.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.CreateSensorReadingRequest;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.SensorReadingResponse;
import ua.nure.leaktrack.service.MonitoringService;

@RestController
@RequestMapping("/api/v1")
public class SensorReadingController {
    private final MonitoringService monitoring;
    public SensorReadingController(MonitoringService monitoring) { this.monitoring = monitoring; }

    @GetMapping("/devices/{id}/readings")
    public PageResponse<SensorReadingResponse> list(@PathVariable UUID id, @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return monitoring.readings(id, from, to, page, size);
    }
    @GetMapping("/sensor-readings/{id}")
    public SensorReadingResponse get(@PathVariable UUID id) { return monitoring.reading(id); }
    @PostMapping("/devices/{id}/readings")
    public ResponseEntity<SensorReadingResponse> create(@PathVariable UUID id, @Valid @RequestBody CreateSensorReadingRequest request) {
        var result = monitoring.ingest(id, request);
        return result.created() ? ResponseEntity.created(URI.create("/api/v1/sensor-readings/" + result.reading().id())).body(result.reading())
                : ResponseEntity.ok(result.reading());
    }
}