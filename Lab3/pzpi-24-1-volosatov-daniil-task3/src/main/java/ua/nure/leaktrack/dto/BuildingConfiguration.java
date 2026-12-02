package ua.nure.leaktrack.dto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.UUID;
import ua.nure.leaktrack.service.DomainValues.DeviceStatus;
public record BuildingConfiguration(@NotNull UUID id,@NotBlank @Size(max=150) String name,
        @NotBlank @Size(max=255) String address,@NotNull @Size(max=1000) List<@NotNull @Valid ZoneConfiguration> zones) {
    public record ZoneConfiguration(@NotNull UUID id,@NotBlank @Size(max=100) String name,@Size(max=4000) String description,
            @NotNull @Size(max=1000) List<@NotNull @Valid DeviceConfiguration> devices,
            @NotNull @Size(max=1000) List<@NotNull @Valid RuleConfiguration> rules) { }
    public record DeviceConfiguration(@NotNull UUID id,@NotNull DeviceStatus status) { }
    public record RuleConfiguration(@NotNull UUID id,@NotNull @Valid UpdateDetectionRuleRequest settings) { }
}
