package ua.nure.leaktrack.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.CreateRepairRecordRequest;
import ua.nure.leaktrack.dto.PageResponse;
import ua.nure.leaktrack.dto.RepairRecordResponse;
import ua.nure.leaktrack.dto.VerifyRepairRequest;
import ua.nure.leaktrack.service.WorkOrderService;

@RestController
@RequestMapping("/api/v1")
public class RepairRecordController {
    private final WorkOrderService work;
    public RepairRecordController(WorkOrderService work) { this.work = work; }

    @GetMapping("/repair-records")
    public PageResponse<RepairRecordResponse> list(@RequestParam(required = false) UUID buildingId, @RequestParam(required = false) UUID incidentId, @RequestParam(required = false) UUID workOrderId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return work.repairs(buildingId, incidentId, workOrderId, page, size);
    }
    @GetMapping("/repair-records/{id}")
    public RepairRecordResponse get(@PathVariable UUID id) { return work.repair(id); }
    @PostMapping("/repair-records")
    public ResponseEntity<RepairRecordResponse> create(@Valid @RequestBody CreateRepairRecordRequest request) {
        var response = work.record(request);
        return ResponseEntity.created(URI.create("/api/v1/repair-records/" + response.id())).body(response);
    }
    @PostMapping("/repair-records/{id}/verification")
    public RepairRecordResponse verify(@PathVariable UUID id, @Valid @RequestBody VerifyRepairRequest request) {
        return work.verify(id, request);
    }
}