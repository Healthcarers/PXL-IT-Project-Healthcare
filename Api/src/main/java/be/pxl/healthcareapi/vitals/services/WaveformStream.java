package be.pxl.healthcareapi.vitals.services;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.waveforms.WaveformSource;

final class WaveformStream {
    private static final double RATE_SMOOTH_TAU_MS = 100.0;
    private static final double SNAP_EPSILON = 1e-3;

    private final WaveformSource source;
    private long nextIndex;
    private double phase;
    private double smoothHeartRate = Double.NaN;
    private double smoothRespRate = Double.NaN;

    WaveformStream(WaveformSource source) {
        this.source = source;
    }

    WaveformSource source() { return source; }
    long nextIndex() { return nextIndex; }

    void startAt(long index) { nextIndex = index; }

    double nextSample(VitalsSnapshot vitals) {
        double dtMs = 1000.0 / source.sampleRate();
        VitalsSnapshot effective = smoothRates(vitals, dtMs);
        double period = source.periodMs(effective);
        if (period <= 0) period = 1000.0;

        double value = Math.round(source.valueAt(phase * period, effective) * 1000) / 1000.0;
        phase = (phase + dtMs / period) % 1.0;
        nextIndex++;
        return value;
    }

    private VitalsSnapshot smoothRates(VitalsSnapshot vitals, double dtMs) {
        double alpha = dtMs / (RATE_SMOOTH_TAU_MS + dtMs);
        smoothHeartRate = smoothRate(smoothHeartRate, vitals.heartRate(), alpha);
        smoothRespRate = smoothRate(smoothRespRate, vitals.respRate(), alpha);

        if (smoothHeartRate == vitals.heartRate() && smoothRespRate == vitals.respRate()) {
            return vitals;
        }
        return new VitalsSnapshot(
                smoothHeartRate,
                vitals.spo2(),
                smoothRespRate,
                vitals.etco2(),
                vitals.ampScale(),
                vitals.sysIbp(),
                vitals.diasIbp(),
                vitals.temperature()
        );
    }

    private static double smoothRate(double current, double target, double alpha) {
        if (Double.isNaN(current) || current <= 0 || target <= 0) {
            return target;
        }
        double next = current + alpha * (target - current);
        return Math.abs(target - next) <= SNAP_EPSILON ? target : next;
    }
}
