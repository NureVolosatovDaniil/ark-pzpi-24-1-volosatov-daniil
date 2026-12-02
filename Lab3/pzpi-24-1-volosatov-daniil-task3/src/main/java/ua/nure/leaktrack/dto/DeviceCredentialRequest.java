package ua.nure.leaktrack.dto;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record DeviceCredentialRequest(@NotBlank @Size(min=32,max=72)
        @JsonProperty(access=JsonProperty.Access.WRITE_ONLY) String secret) {
    @Override public String toString() { return "DeviceCredentialRequest[redacted]"; }
}
