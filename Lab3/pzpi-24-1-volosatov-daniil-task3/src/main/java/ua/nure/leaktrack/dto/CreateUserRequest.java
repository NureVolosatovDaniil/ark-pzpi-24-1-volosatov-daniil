package ua.nure.leaktrack.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ua.nure.leaktrack.persistence.entity.UserRole;

public record CreateUserRequest(
        @NotBlank @Size(max = 200) String fullName,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 12, max = 72) @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String password,
        @Size(max = 20) String phone,
        @NotNull UserRole role) {
    @Override
    public String toString() {
        return "CreateUserRequest[redacted]";
    }
}