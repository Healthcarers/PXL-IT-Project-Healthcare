package be.pxl.healthcareapi.dto;

import be.pxl.healthcareapi.domein.rhythm.RhythmType;
import jakarta.validation.constraints.NotNull;

public record RhythmRequest(@NotNull(message = "Rhythm type is verplicht") RhythmType type) {}
