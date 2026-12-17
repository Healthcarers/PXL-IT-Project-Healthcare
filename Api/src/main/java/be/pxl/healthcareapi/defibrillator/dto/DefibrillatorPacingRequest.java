package be.pxl.healthcareapi.defibrillator.dto;

import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DefibrillatorPacingRequest(
        @NotNull(message = "Pacing-status is verplicht")
        Boolean active,

        @NotNull(message = "Frequentie (ppm) is verplicht")
        @Min(value = PacingState.MIN_RATE_PPM, message = "Frequentie moet minstens 30 ppm zijn")
        @Max(value = PacingState.MAX_RATE_PPM, message = "Frequentie mag maximaal 180 ppm zijn")
        Integer ratePpm,

        @NotNull(message = "Stroomsterkte (mA) is verplicht")
        @Min(value = PacingState.MIN_CURRENT_MA, message = "Stroomsterkte moet minstens 0 mA zijn")
        @Max(value = PacingState.MAX_CURRENT_MA, message = "Stroomsterkte mag maximaal 100 mA zijn")
        Integer currentMa,

        @Size(max = 6, message = "Roomcode mag maximaal 6 tekens bevatten")
        String roomCode
) {
}
