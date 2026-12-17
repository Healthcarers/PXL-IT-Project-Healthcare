package be.pxl.healthcareapi.vitals.controller;

import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.dto.RhythmInfo;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/api/rhythms")
public class RhythmController {

    @GetMapping
    public ResponseEntity<List<RhythmInfo>> list() {
        List<RhythmInfo> rhythms = Arrays.stream(RhythmType.values())
                .map(RhythmInfo::from)
                .toList();
        return ResponseEntity.ok(rhythms);
    }
}
