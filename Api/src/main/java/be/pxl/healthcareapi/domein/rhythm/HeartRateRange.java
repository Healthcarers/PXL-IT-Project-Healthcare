package be.pxl.healthcareapi.domein.rhythm;

public record HeartRateRange(double min, double defaultBpm, double max) {
    public HeartRateRange {
        if (min > defaultBpm || defaultBpm > max) {
            throw new IllegalArgumentException("Expected min <= default <= max");
        }
    }
}
