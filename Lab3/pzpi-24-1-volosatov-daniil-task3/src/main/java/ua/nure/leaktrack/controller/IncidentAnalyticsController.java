package ua.nure.leaktrack.controller;
import java.time.Instant;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.service.IncidentAnalyticsService;
import ua.nure.leaktrack.dto.PageResponse;
@RestController
@RequestMapping("/api/v1")
public class IncidentAnalyticsController {
    private final IncidentAnalyticsService analytics;
    public IncidentAnalyticsController(IncidentAnalyticsService analytics) {this.analytics=analytics;}
    @GetMapping("/buildings/{id}/incident-summary")
    public IncidentAnalyticsService.Summary summary(@PathVariable UUID id,@RequestParam(required=false) Instant from,
            @RequestParam(required=false) Instant to) { return analytics.summary(id,from,to); }
    @GetMapping("/incidents/{id}/detection-evidence")
    public PageResponse<IncidentAnalyticsService.Evidence> evidence(@PathVariable UUID id,@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="20") int size) {return analytics.evidence(id,page,size);}
}
