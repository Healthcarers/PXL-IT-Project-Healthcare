package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.Beat;
import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import org.springframework.stereotype.Component;

@Component
public class EcgSource implements BeatDrivenSource {

    private static final double PRE_ONSET_MS = 150;   // P wave starts before the onset
    private static final double POST_ONSET_MS = 900;  // T wave tail ends before this
    static final double MAX_TIME_SCALE = 1.5;         // PR/QT plateau below ~27 bpm

    public static double rOffsetMs(double rrMs) {
        return 160.0 * timeScale(rrMs);
    }

    private static double timeScale(double rrMs) {
        return Math.min(Math.sqrt(rrMs / 1000.0), MAX_TIME_SCALE);
    }

    @Override public String channel() { return "ecg"; }
    @Override public int sampleRate() { return 250; }
    @Override public String unit() { return "mV"; }
    @Override public double yMin() { return -1; }
    @Override public double yMax() { return 2; }

    @Override
    public double periodMs(VitalsSnapshot v) {
        return v.heartRate() > 0 ? 60000.0 / v.heartRate() : 1000;
    }

    @Override
    public double valueAt(double tMs, VitalsSnapshot v, RhythmType rhythm, BeatTimeline beats) {
        if (v.heartRate() <= 0 || rhythm == RhythmType.ASYSTOLE) return 0;

        double sum = 0;
        for (Beat b : beats.beats()) {
            double dt = tMs - b.onsetMs();
            if (dt > -PRE_ONSET_MS && dt < POST_ONSET_MS) {
                sum += beat(dt, b.rrMs());
            }
        }
        return sum * v.ampScale();
    }

    /** Morphology for one sinus beat. Waves are placed relative to R and scaled by the beat's RR. */
    private static double beat(double dt, double rrMs) {
        double k = timeScale(rrMs);
        double r = 160 * k;

        double p = gaussian(dt, 0, Math.max(12, 25 * k), 0.15);
        double q = gaussian(dt, r - 20, 8, -0.15);
        double rPeak = gaussian(dt, r, 10, 1.0);
        double s = gaussian(dt, r + 20, 8, -0.25);
        double t = gaussian(dt, r + 180 * k, Math.max(15, 45 * k), 0.3);

        return p + q + rPeak + s + t;
    }

    private static double gaussian(double t, double center, double sigma, double amp) {
        double d = t - center;
        return amp * Math.exp(-(d * d) / (2 * sigma * sigma));
    }
}