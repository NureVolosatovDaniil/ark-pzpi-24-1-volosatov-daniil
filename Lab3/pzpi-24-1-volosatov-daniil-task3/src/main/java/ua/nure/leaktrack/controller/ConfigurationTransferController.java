package ua.nure.leaktrack.controller;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.BuildingConfiguration;
import ua.nure.leaktrack.service.ConfigurationTransferService;
@RestController
@RequestMapping("/api/v1/administration")
public class ConfigurationTransferController {
    private final ConfigurationTransferService transfer;
    public ConfigurationTransferController(ConfigurationTransferService transfer) {this.transfer=transfer;}
    @GetMapping("/buildings/{id}/configuration")
    public BuildingConfiguration export(@PathVariable UUID id) {return transfer.export(id);}
    @PostMapping("/configuration-import")
    public BuildingConfiguration apply(@Valid @RequestBody BuildingConfiguration document) {return transfer.apply(document);}
}
