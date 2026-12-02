package ua.nure.leaktrack.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.*;
import ua.nure.leaktrack.service.DeviceAuthenticationService;

@RestController
@RequestMapping("/api/v1")
public class DeviceAuthenticationController {
    private final DeviceAuthenticationService devices;
    public DeviceAuthenticationController(DeviceAuthenticationService devices) { this.devices=devices; }
    @PutMapping("/devices/{id}/credential")
    public ResponseEntity<Void> credential(@PathVariable UUID id,@Valid @RequestBody DeviceCredentialRequest request) {
        devices.rotate(id,request.secret()); return ResponseEntity.noContent().build();
    }
    @PostMapping("/iot/devices/{id}/readings")
    public ResponseEntity<SensorReadingResponse> submit(@PathVariable UUID id,
            @RequestHeader(value="X-Device-Key",required=false) String secret,@Valid @RequestBody CreateSensorReadingRequest request) {
        var result=devices.submit(id,secret,request);
        return result.created() ? ResponseEntity.created(URI.create("/api/v1/sensor-readings/"+result.reading().id())).body(result.reading())
                : ResponseEntity.ok(result.reading());
    }
}
