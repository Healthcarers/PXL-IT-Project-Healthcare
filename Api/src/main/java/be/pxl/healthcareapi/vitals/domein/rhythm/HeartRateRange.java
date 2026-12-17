package be.pxl.healthcareapi.vitals.domein.rhythm;

public record HeartRateRange(double min, double defaultBpm, double max) {
    public HeartRateRange {
        if (min > defaultBpm || defaultBpm > max) {
            throw new IllegalArgumentException("Expected min <= default <= max");
        }
    }
}
