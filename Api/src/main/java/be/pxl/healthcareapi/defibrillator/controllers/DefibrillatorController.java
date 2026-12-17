package be.pxl.healthcareapi.defibrillator.controllers;

import be.pxl.healthcareapi.defibrillator.dto.DefibrillatorPacingRequest;
import be.pxl.healthcareapi.defibrillator.dto.DefibrillatorShockRequest;
import be.pxl.healthcareapi.defibrillator.dto.PacingStatusResponse;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.exception.BadRequestException;
import be.pxl.healthcareapi.defibrillator.services.DefibrillatorService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Endpoints voor het bedienen van de defibrillator tijdens een simulatie.
 */
@RestController
@RequestMapping("/api/defibrillator")
public class DefibrillatorController {
    private final DefibrillatorService defibrillatorService;

    public DefibrillatorController(DefibrillatorService defibrillatorService) {
        this.defibrillatorService = defibrillatorService;
    }

    /**
     * Dient een defibrillatorschok toe en retourneert de directe vitals (flatline vóór herstel).
     */
    @PostMapping("/shock")
    public ResponseEntity<VitalsResponse> shock(
            @Valid @RequestBody DefibrillatorShockRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(VitalsResponse.from(
                defibrillatorService.deliverShock(request, userId(jwt))
        ));
    }

    /**
     * Zet actieve hartstimulatie (pacing) aan/uit of past frequentie (ppm) en stroomsterkte (mA) aan.
     */
    @PutMapping("/pacing")
    public ResponseEntity<PacingStatusResponse> pacing(
            @Valid @RequestBody DefibrillatorPacingRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(defibrillatorService.updatePacing(request, userId(jwt)));
    }

    private static UUID userId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new BadRequestException("Ongeldige gebruikers-ID");
        }
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException exception) {
            throw new BadRequestException("Ongeldige gebruikers-ID");
        }
    }
}
