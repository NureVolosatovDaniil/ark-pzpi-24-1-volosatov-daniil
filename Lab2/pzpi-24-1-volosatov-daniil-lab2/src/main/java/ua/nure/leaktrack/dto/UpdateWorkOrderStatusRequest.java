package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotNull;
import ua.nure.leaktrack.service.DomainValues.WorkOrderStatus;

public record UpdateWorkOrderStatusRequest(@NotNull WorkOrderStatus status) {
}