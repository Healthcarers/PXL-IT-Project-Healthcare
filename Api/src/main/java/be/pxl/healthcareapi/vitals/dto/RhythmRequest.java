package be.pxl.healthcareapi.vitals.dto;

import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import jakarta.validation.constraints.NotNull;

public record RhythmRequest(@NotNull(message = "Rhythm type is verplicht") RhythmType type) {}
