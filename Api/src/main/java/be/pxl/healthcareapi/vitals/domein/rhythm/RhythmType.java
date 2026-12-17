package be.pxl.healthcareapi.vitals.domein.rhythm;

public enum RhythmType {
    SINUS(new HeartRateRange(0, 75, 220)),
    ASYSTOLE(new HeartRateRange(0, 0, 0));

    private final HeartRateRange heartRate;

    RhythmType(HeartRateRange heartRate) {
        this.heartRate = heartRate;
    }

    public HeartRateRange heartRate() {
        return heartRate;
    }
}
