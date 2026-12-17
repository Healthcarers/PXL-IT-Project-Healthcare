package be.pxl.healthcareapi.vitals.domein.rhythm;

public record Beat(double onsetMs, double rrMs, boolean paced) {
    public Beat(double onsetMs, double rrMs) {
        this(onsetMs, rrMs, false);
    }
}
