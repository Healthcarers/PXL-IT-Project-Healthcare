package be.pxl.healthcareapi.authentication.dto;

import jakarta.validation.constraints.NotBlank;

public record PersonIdRequest(@NotBlank String uuid) {
}
