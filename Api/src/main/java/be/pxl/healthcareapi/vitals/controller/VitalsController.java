package be.pxl.healthcareapi.vitals.controller;

import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.vitals.dto.VitalsUpdateRequest;
import be.pxl.healthcareapi.vitals.services.VitalsService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/vitals")
public class VitalsController {
    private final VitalsService vitalsService;

    public VitalsController(VitalsService vitalsService) {
        this.vitalsService = vitalsService;
    }

    @GetMapping
    public ResponseEntity<VitalsResponse> get() {
        return new ResponseEntity<>(VitalsResponse.from(vitalsService.get()), HttpStatus.OK);
    }

    @PatchMapping
    public ResponseEntity<VitalsResponse> update(@RequestBody VitalsUpdateRequest request) {
        return new  ResponseEntity<>(VitalsResponse.from(vitalsService.update(request)), HttpStatus.OK);
    }
}
