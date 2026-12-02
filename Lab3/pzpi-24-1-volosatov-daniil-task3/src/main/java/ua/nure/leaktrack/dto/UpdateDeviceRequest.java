package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotNull;
import ua.nure.leaktrack.service.DomainValues.DeviceStatus;

public record UpdateDeviceRequest(@NotNull DeviceStatus status) {
}