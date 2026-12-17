package be.pxl.healthcareapi.vitals.domein.rhythm;

public enum RhythmType {
    SINUS(new HeartRateRange(0, 75, 220));

    private final HeartRateRange heartRate;

    RhythmType(HeartRateRange heartRate) {
        this.heartRate = heartRate;
    }

    public HeartRateRange heartRate() {
        return heartRate;
    }
}
