package ua.nure.leaktrack.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.CreateWorkOrderRequest;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.UpdateWorkOrderStatusRequest;
import ua.nure.leaktrack.dto.WorkOrderResponse;
import ua.nure.leaktrack.service.WorkOrderService;

@RestController
@RequestMapping("/api/v1")
public class WorkOrderController {
    private final WorkOrderService work;
    public WorkOrderController(WorkOrderService work) { this.work = work; }

    @GetMapping("/work-orders")
    public PageResponse<WorkOrderResponse> list(@RequestParam(required = false) UUID buildingId, @RequestParam(required = false) UUID incidentId, @RequestParam(required = false) UUID technicianId,
            @RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) { return work.list(buildingId, incidentId, technicianId, status, page, size); }
    @GetMapping("/work-orders/{id}")
    public WorkOrderResponse get(@PathVariable UUID id) { return work.get(id); }
    @PostMapping("/work-orders")
    public ResponseEntity<WorkOrderResponse> create(@Valid @RequestBody CreateWorkOrderRequest request) {
        var response = work.create(request);
        return ResponseEntity.created(URI.create("/api/v1/work-orders/" + response.id())).body(response);
    }
    @PatchMapping("/work-orders/{id}/status")
    public WorkOrderResponse start(@PathVariable UUID id, @Valid @RequestBody UpdateWorkOrderStatusRequest request) {
        return work.start(id, request);
    }
}