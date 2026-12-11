package be.pxl.healthcareapi.authentication.dto;

public record LoginResponse (String accesToken, String refreshToken) {
}
