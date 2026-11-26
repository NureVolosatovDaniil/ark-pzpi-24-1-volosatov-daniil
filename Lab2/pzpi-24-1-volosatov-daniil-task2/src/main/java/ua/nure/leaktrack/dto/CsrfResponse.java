package ua.nure.leaktrack.dto;

public record CsrfResponse(String token, String headerName) {
}