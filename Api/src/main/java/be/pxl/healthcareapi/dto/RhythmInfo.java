package be.pxl.healthcareapi.dto;

import be.pxl.healthcareapi.domein.rhythm.RhythmType;

public record RhythmInfo(String type, double min, double defaultBpm, double max) {
    public static RhythmInfo from(RhythmType t) {
        var r = t.heartRate();
        return new RhythmInfo(t.name(), r.min(), r.defaultBpm(), r.max());
    }
}
