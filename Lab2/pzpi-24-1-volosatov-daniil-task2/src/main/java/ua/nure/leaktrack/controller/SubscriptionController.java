package ua.nure.leaktrack.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.BuildingSubscriptionResponse;
import ua.nure.leaktrack.dto.CreateBuildingSubscriptionRequest;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.SubscriptionPlanRequest;
import ua.nure.leaktrack.dto.SubscriptionPlanResponse;
import ua.nure.leaktrack.dto.UpdateBuildingSubscriptionRequest;
import ua.nure.leaktrack.service.SubscriptionService;

@RestController
@RequestMapping("/api/v1")
public class SubscriptionController {
    private final SubscriptionService subscriptions;
    public SubscriptionController(SubscriptionService subscriptions) { this.subscriptions = subscriptions; }

    @GetMapping("/subscription-plans")
    public PageResponse<SubscriptionPlanResponse> plans(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) { return subscriptions.plans(page, size); }
    @PostMapping("/subscription-plans")
    public ResponseEntity<SubscriptionPlanResponse> createPlan(@Valid @RequestBody SubscriptionPlanRequest request) {
        var response = subscriptions.savePlan(null, request);
        return ResponseEntity.created(URI.create("/api/v1/subscription-plans/" + response.id())).body(response);
    }
    @PutMapping("/subscription-plans/{id}")
    public SubscriptionPlanResponse updatePlan(@PathVariable UUID id, @Valid @RequestBody SubscriptionPlanRequest request) {
        return subscriptions.savePlan(id, request);
    }
    @GetMapping("/building-subscriptions")
    public PageResponse<BuildingSubscriptionResponse> list(@RequestParam(required = false) UUID buildingId, @RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return subscriptions.list(buildingId, status, page, size);
    }
    @GetMapping("/building-subscriptions/{id}")
    public BuildingSubscriptionResponse get(@PathVariable UUID id) { return subscriptions.get(id); }
    @PostMapping("/building-subscriptions")
    public ResponseEntity<BuildingSubscriptionResponse> create(@Valid @RequestBody CreateBuildingSubscriptionRequest request) {
        var response = subscriptions.create(request);
        return ResponseEntity.created(URI.create("/api/v1/building-subscriptions/" + response.id())).body(response);
    }
    @PutMapping("/building-subscriptions/{id}")
    public BuildingSubscriptionResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateBuildingSubscriptionRequest request) {
        return subscriptions.update(id, request);
    }
}