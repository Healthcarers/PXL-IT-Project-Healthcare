package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.Beat;
import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import org.springframework.stereotype.Component;

@Component
public class EcgSource implements BeatDrivenSource {

    private static final double PRE_ONSET_MS = 150;   // P wave starts before the onset
    private static final double POST_ONSET_MS = 900;  // T wave tail ends before this
    static final double MAX_TIME_SCALE = 1.5;         // PR/QT plateau below ~27 bpm
    static final double PACED_R_OFFSET_MS = 40.0;

    public static double rOffsetMs(double rrMs) {
        return 160.0 * timeScale(rrMs);
    }

    public static double rOffsetMs(Beat beat) {
        return beat.paced() ? PACED_R_OFFSET_MS : rOffsetMs(beat.rrMs());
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
        return valueAt(tMs, v, rhythm, beats, PacingState.OFF);
    }

    @Override
    public double valueAt(double tMs, VitalsSnapshot v, RhythmType rhythm, BeatTimeline beats, PacingState pacing) {
        PacingState effectivePacing = pacing == null ? PacingState.OFF : pacing;

        double sum = 0;
        if (v.heartRate() > 0) {
            for (Beat b : beats.beats()) {
                double dt = tMs - b.onsetMs();
                if (dt > -PRE_ONSET_MS && dt < POST_ONSET_MS) {
                    if (b.paced()) {
                        int spikeCurrentMa = Math.max(effectivePacing.currentMa(), PacingState.CAPTURE_THRESHOLD_MA);
                        sum += pacedBeat(dt, b.rrMs(), spikeCurrentMa);
                    } else {
                        sum += beat(dt, b.rrMs());
                    }
                }
            }
        }
        if (effectivePacing.emitsUncapturedSpikes(v.heartRate())) {
            sum += uncapturedSpikeAt(tMs, effectivePacing);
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

    /** Morphology for a ventricular-paced beat with electrical capture: sharp spike, wide QRS and discordant T wave. */
    private static double pacedBeat(double dt, double rrMs, int currentMa) {
        double k = timeScale(rrMs);
        double r = PACED_R_OFFSET_MS;

        double spike = pacingSpike(dt, currentMa);
        double q = gaussian(dt, r - 24, 9, -0.18);
        double rPeak = gaussian(dt, r, 20, 1.15);
        double s = gaussian(dt, r + 34, 14, -0.45);
        double t = gaussian(dt, r + 190 * k, Math.max(20, 48 * k), -0.32);

        return spike + q + rPeak + s + t;
    }

    private static double uncapturedSpikeAt(double tMs, PacingState pacing) {
        double paceRr = 60000.0 / pacing.ratePpm();
        double phase = ((tMs % paceRr) + paceRr) % paceRr;
        double dt = phase > paceRr / 2.0 ? phase - paceRr : phase;
        if (Math.abs(dt) > 30.0) {
            return 0.0;
        }
        return pacingSpike(dt, pacing.currentMa());
    }

    private static double pacingSpike(double dt, int currentMa) {
        double ratio = Math.clamp(currentMa, 0, PacingState.MAX_CURRENT_MA) / (double) PacingState.MAX_CURRENT_MA;
        double intensity = 0.9 + 0.75 * ratio;
        return gaussian(dt, 0, 3.5, intensity) + gaussian(dt, 6, 3.5, -0.3);
    }

    private static double gaussian(double t, double center, double sigma, double amp) {
        double d = t - center;
        return amp * Math.exp(-(d * d) / (2 * sigma * sigma));
    }
}