package be.pxl.healthcareapi.defibrillator.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DefibrillatorShockRequest(
        @NotNull(message = "Energie in joules is verplicht")
        @Min(value = 10, message = "Energie moet minstens 10 J zijn")
        @Max(value = 360, message = "Energie mag maximaal 360 J zijn")
        Integer energyJoules,

        @NotBlank(message = "Roomcode is verplicht")
        @Size(max = 6, message = "Roomcode mag maximaal 6 tekens bevatten")
        String roomCode
) {
}
