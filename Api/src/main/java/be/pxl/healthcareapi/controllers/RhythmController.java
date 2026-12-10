package be.pxl.healthcareapi.controllers;

import be.pxl.healthcareapi.dto.RhythmInfo;
import be.pxl.healthcareapi.dto.RhythmRequest;
import be.pxl.healthcareapi.services.RhythmService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/rhythm")
public class RhythmController {
    private final RhythmService rhythm;

    public RhythmController(RhythmService rhythm) {
        this.rhythm = rhythm;
    }

    @GetMapping
    public RhythmInfo current() {
        return RhythmInfo.from(rhythm.current());
    }

    @PutMapping
    public RhythmInfo set(@RequestBody RhythmRequest body) {
        rhythm.set(body.type());
        return RhythmInfo.from(rhythm.current());
    }
}
