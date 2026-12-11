package be.pxl.healthcareapi.admin.dto;

import be.pxl.healthcareapi.authentication.domein.Role;

import java.time.LocalDate;
import java.util.UUID;

public record AdminAccountResponse(
        UUID id,
        String firstname,
        String lastname,
        String email,
        Role role,
        LocalDate createdAt
) {
}
