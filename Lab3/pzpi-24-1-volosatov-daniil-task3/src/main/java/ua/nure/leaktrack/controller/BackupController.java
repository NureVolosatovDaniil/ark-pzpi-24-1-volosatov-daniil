package ua.nure.leaktrack.controller;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.service.BackupService;
@RestController
@RequestMapping("/api/v1/administration/backups")
public class BackupController {
    private final BackupService backups;
    public BackupController(BackupService backups) {this.backups=backups;}
    @GetMapping public List<BackupService.Archive> list() {return backups.list();}
    @PostMapping public ResponseEntity<BackupService.Archive> create() {return ResponseEntity.status(201).body(backups.create());}
    @PostMapping("/{id}/recovery") public ResponseEntity<Void> recover(@PathVariable UUID id) {
        backups.recover(id);return ResponseEntity.noContent().build();
    }
}
