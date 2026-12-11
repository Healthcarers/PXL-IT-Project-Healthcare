
package be.pxl.healthcareapi.authentication.dto;

import be.pxl.healthcareapi.authentication.domein.Role;
import java.util.UUID;

public record AuthResponse(
        UUID id,
        String firstname,
        String lastname,
        Role role
) {
}
