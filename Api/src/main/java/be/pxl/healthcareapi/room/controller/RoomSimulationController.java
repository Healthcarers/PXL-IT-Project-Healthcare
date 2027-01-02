package be.pxl.healthcareapi.room.controller;

import be.pxl.healthcareapi.vitals.domein.waveforms.TwelveLeadEcgGenerator;
import be.pxl.healthcareapi.vitals.dto.RhythmInfo;
import be.pxl.healthcareapi.vitals.dto.RhythmRequest;
import be.pxl.healthcareapi.vitals.dto.TwelveLeadEcgResponse;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.vitals.services.TwelveLeadRecorder;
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
    private final TwelveLeadEcgGenerator twelveLeadEcgGenerator;
    private final TwelveLeadRecorder twelveLeadRecorder;

    public RoomSimulationController(RoomSimulationOperations simulations,
                                    TwelveLeadEcgGenerator twelveLeadEcgGenerator,
                                    TwelveLeadRecorder twelveLeadRecorder) {
        this.simulations = simulations;
        this.twelveLeadEcgGenerator = twelveLeadEcgGenerator;
        this.twelveLeadRecorder = twelveLeadRecorder;
    }

    @GetMapping("/vitals")
    public ResponseEntity<VitalsResponse> vitals(@PathVariable String code,
                                                 @AuthenticationPrincipal Jwt jwt) {
        VitalsResponse vitals = simulations.getVitals(code, userId(jwt));
        return vitals == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(vitals);
    }

    @GetMapping("/rhythm")
    public ResponseEntity<RhythmInfo> rhythm(@PathVariable String code,
                                             @AuthenticationPrincipal Jwt jwt) {
        RhythmInfo rhythm = simulations.getRhythm(code, userId(jwt));
        return rhythm == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(rhythm);
    }

    @GetMapping("/ecg/12-lead")
    public ResponseEntity<TwelveLeadEcgResponse> captureTwelveLeadEcg(@PathVariable String code,
                                                                      @AuthenticationPrincipal Jwt jwt) {
        RoomSimulationService.StreamState state = simulations.getActiveStreamState(code, userId(jwt));
        if (state == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(
                twelveLeadRecorder.snapshot(code)
                        .orElseGet(() -> twelveLeadEcgGenerator.generate(state.vitals(), state.rhythm()))
        );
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

    @PutMapping("/simulation/rhythm")
    public RoomSimulationService.State updateRhythm(@PathVariable String code, @AuthenticationPrincipal Jwt jwt,
                                                    @Valid @RequestBody RhythmRequest request) {
        return simulations.updateRhythm(code, userId(jwt), request.type());
    }

    private static UUID userId(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException exception) {
            throw new BadRequestException("Ongeldige gebruikers-ID");
        }
    }
}
