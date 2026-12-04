package be.pxl.healthcareapi.controllers;

import be.pxl.healthcareapi.dto.DefibrillatorShockRequest;
import be.pxl.healthcareapi.dto.VitalsResponse;
import be.pxl.healthcareapi.services.DefibrillatorService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
    public ResponseEntity<VitalsResponse> shock(@Valid @RequestBody DefibrillatorShockRequest request) {
        return ResponseEntity.ok(VitalsResponse.from(defibrillatorService.deliverShock(request)));
    }
}
