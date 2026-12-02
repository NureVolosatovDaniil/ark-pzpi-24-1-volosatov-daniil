package ua.nure.leaktrack.dto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record RejectIncidentRequest(@NotBlank @Size(max=4000) String reason) { }
