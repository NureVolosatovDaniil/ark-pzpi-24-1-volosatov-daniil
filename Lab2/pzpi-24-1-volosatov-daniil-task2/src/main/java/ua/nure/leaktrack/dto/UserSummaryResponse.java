package ua.nure.leaktrack.dto;

import java.util.UUID;

public record UserSummaryResponse(UUID id, String fullName) {
}