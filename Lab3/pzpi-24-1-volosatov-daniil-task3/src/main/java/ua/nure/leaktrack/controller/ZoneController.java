package ua.nure.leaktrack.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.CreateZoneRequest;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.UpdateZoneRequest;
import ua.nure.leaktrack.dto.ZoneResponse;
import ua.nure.leaktrack.service.BuildingService;

@RestController
@RequestMapping("/api/v1")
public class ZoneController {
    private final BuildingService buildings;
    public ZoneController(BuildingService buildings) { this.buildings = buildings; }

    @GetMapping("/zones")
    public PageResponse<ZoneResponse> list(@RequestParam(required = false) UUID buildingId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return buildings.zones(buildingId, page, size);
    }
    @GetMapping("/zones/{id}")
    public ZoneResponse get(@PathVariable UUID id) { return buildings.zone(id); }
    @PostMapping("/zones")
    public ResponseEntity<ZoneResponse> create(@Valid @RequestBody CreateZoneRequest request) {
        var response = buildings.createZone(request);
        return ResponseEntity.created(URI.create("/api/v1/zones/" + response.id())).body(response);
    }
    @PutMapping("/zones/{id}")
    public ZoneResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateZoneRequest request) {
        return buildings.updateZone(id, request);
    }
}