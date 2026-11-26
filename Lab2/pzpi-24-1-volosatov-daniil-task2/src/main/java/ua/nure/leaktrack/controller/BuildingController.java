package ua.nure.leaktrack.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.BuildingRequest;
import ua.nure.leaktrack.dto.BuildingResponse;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.service.BuildingService;

@RestController
@RequestMapping("/api/v1")
public class BuildingController {
    private final BuildingService buildings;
    public BuildingController(BuildingService buildings) { this.buildings = buildings; }

    @GetMapping("/buildings")
    public PageResponse<BuildingResponse> list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) { return buildings.buildings(page, size); }
    @GetMapping("/buildings/{id}")
    public BuildingResponse get(@PathVariable UUID id) { return buildings.building(id); }
    @PostMapping("/buildings")
    public ResponseEntity<BuildingResponse> create(@Valid @RequestBody BuildingRequest request) {
        var response = buildings.saveBuilding(null, request);
        return ResponseEntity.created(URI.create("/api/v1/buildings/" + response.id())).body(response);
    }
    @PutMapping("/buildings/{id}")
    public BuildingResponse update(@PathVariable UUID id, @Valid @RequestBody BuildingRequest request) {
        return buildings.saveBuilding(id, request);
    }
}