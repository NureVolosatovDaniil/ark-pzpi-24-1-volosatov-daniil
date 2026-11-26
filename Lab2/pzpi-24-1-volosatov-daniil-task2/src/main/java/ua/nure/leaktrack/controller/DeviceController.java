package ua.nure.leaktrack.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.CreateDeviceRequest;
import ua.nure.leaktrack.dto.DeviceResponse;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.UpdateDeviceRequest;
import ua.nure.leaktrack.service.DomainValues.DeviceStatus;
import ua.nure.leaktrack.service.MonitoringService;

@RestController
@RequestMapping("/api/v1")
public class DeviceController {
    private final MonitoringService monitoring;
    public DeviceController(MonitoringService monitoring) { this.monitoring = monitoring; }

    @GetMapping("/devices")
    public PageResponse<DeviceResponse> list(@RequestParam(required = false) UUID buildingId, @RequestParam(required = false) UUID zoneId, @RequestParam(required = false) DeviceStatus status, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return monitoring.devices(buildingId, zoneId, status, page, size);
    }
    @GetMapping("/devices/{id}")
    public DeviceResponse get(@PathVariable UUID id) { return monitoring.device(id); }
    @PostMapping("/devices")
    public ResponseEntity<DeviceResponse> create(@Valid @RequestBody CreateDeviceRequest request) {
        var response = monitoring.createDevice(request);
        return ResponseEntity.created(URI.create("/api/v1/devices/" + response.id())).body(response);
    }
    @PutMapping("/devices/{id}")
    public DeviceResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateDeviceRequest request) {
        return monitoring.updateDevice(id, request);
    }
}