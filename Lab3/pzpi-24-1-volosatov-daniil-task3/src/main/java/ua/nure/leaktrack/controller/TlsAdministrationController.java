package ua.nure.leaktrack.controller;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.service.TlsAdministrationService;
@RestController
@RequestMapping("/api/v1/administration")
public class TlsAdministrationController {
    private final TlsAdministrationService tls;
    public TlsAdministrationController(TlsAdministrationService tls) {this.tls=tls;}
    @GetMapping("/tls") public TlsAdministrationService.Status status() {return tls.inspect();}
}
