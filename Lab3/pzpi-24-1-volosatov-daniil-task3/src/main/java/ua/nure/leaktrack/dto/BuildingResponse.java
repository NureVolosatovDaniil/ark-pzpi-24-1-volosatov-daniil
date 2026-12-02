package ua.nure.leaktrack.dto;

import java.util.UUID;

public record BuildingResponse(UUID id, String name, String address) {
}