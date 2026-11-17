package ua.nure.leaktrack.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ua.nure.leaktrack.service.DomainValues.AccountStatus;

public record UpdateUserRequest(
        @NotBlank @Size(max = 200) String fullName,
        @Size(max = 20) String phone,
        @NotNull AccountStatus status) {
}