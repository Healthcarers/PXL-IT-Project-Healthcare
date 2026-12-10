package be.pxl.healthcareapi.room.controller;

import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.scenario.dto.LoadScenarioRequest;
import be.pxl.healthcareapi.scenario.dto.SimulationControlRequest;
import be.pxl.healthcareapi.vitals.dto.VitalsUpdateRequest;
import be.pxl.healthcareapi.exception.BadRequestException;
import be.pxl.healthcareapi.room.services.RoomSimulationOperations;
import be.pxl.healthcareapi.room.services.RoomSimulationService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/rooms/{code}")
public class RoomSimulationController {
    private final RoomSimulationOperations simulations;

    public RoomSimulationController(RoomSimulationOperations simulations) {
        this.simulations = simulations;
    }

    @GetMapping("/vitals")
    public ResponseEntity<VitalsResponse> vitals(@PathVariable String code,
                                                 @AuthenticationPrincipal Jwt jwt) {
        VitalsResponse vitals = simulations.getVitals(code, userId(jwt));
        return vitals == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(vitals);
    }

    @GetMapping("/simulation")
    public RoomSimulationService.State get(@PathVariable String code, @AuthenticationPrincipal Jwt jwt) {
        return simulations.get(code, userId(jwt));
    }

    @PutMapping("/simulation/scenario")
    public RoomSimulationService.State load(@PathVariable String code, @AuthenticationPrincipal Jwt jwt,
                                            @Valid @RequestBody LoadScenarioRequest request) {
        return simulations.load(code, userId(jwt), request.scenarioId());
    }

    @PostMapping("/simulation")
    public RoomSimulationService.State control(@PathVariable String code, @AuthenticationPrincipal Jwt jwt,
                                               @Valid @RequestBody SimulationControlRequest request) {
        return simulations.control(code, userId(jwt), request.action());
    }

    @PatchMapping("/simulation/vitals")
    public RoomSimulationService.State updateVitals(@PathVariable String code, @AuthenticationPrincipal Jwt jwt,
                                                    @RequestBody VitalsUpdateRequest request) {
        return simulations.updateVitals(code, userId(jwt), request);
    }

    private static UUID userId(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException exception) {
            throw new BadRequestException("Ongeldige gebruikers-ID");
        }
    }
}
