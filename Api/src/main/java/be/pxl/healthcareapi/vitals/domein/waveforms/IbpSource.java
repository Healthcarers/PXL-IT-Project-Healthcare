package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.Beat;
import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import org.springframework.stereotype.Component;

/**
 * Invasive blood pressure (IBP) waveform, in mmHg.
 *
 * The trace is built as a normalized wave from 0 to 1, then mapped onto the
 * range between diastolic and systolic pressure. The trough sits at diastolic,
 * the systolic peak at systolic, and the dicrotic notch and wave in between.
 * Because the amplitude comes from the vitals, changing sysIBP or diasIBP
 * changes the trace height directly.
 */
@Component
public class IbpSource implements BeatDrivenSource {

    private static final double MIN_PHASE = -0.35;
    private static final double MAX_PHASE = 1.15;
    private static final double MAX_PULSE_RR_MS = 2250.0;

    // Systolic upstroke and decay, as fractions of the beat's RR interval after R-peak
    private static final double SYS_CENTER = 0.15;
    private static final double SYS_RISE = 0.06;
    private static final double SYS_FALL = 0.12;

    // Dicrotic wave after the notch (aortic valve closure)
    private static final double DIC_CENTER = 0.42;
    private static final double DIC_AMP = 0.35;
    private static final double DIC_RISE = 0.05;
    private static final double DIC_FALL = 0.10;

    @Override public String channel() { return "ibp"; }
    @Override public int sampleRate() { return 125; }
    @Override public String unit() { return "mmHg"; }
    @Override public double yMin() { return 0; }
    @Override public double yMax() { return 300; }

    @Override
    public double periodMs(VitalsSnapshot v) {
        return v.heartRate() > 0 ? 60000.0 / v.heartRate() : 1000;
    }

    @Override
    public double valueAt(double tMs, VitalsSnapshot v, RhythmType rhythm, BeatTimeline beats) {
        if (v.heartRate() <= 0 || rhythm == RhythmType.ASYSTOLE) return 0;

        double wave = 0;
        for (Beat b : beats.beats()) {
            double rOffset = EcgSource.rOffsetMs(b.rrMs());
            double pulseRr = Math.min(b.rrMs(), MAX_PULSE_RR_MS);
            double p = (tMs - (b.onsetMs() + rOffset)) / pulseRr;
            if (p > MIN_PHASE && p < MAX_PHASE) {
                wave += beatWave(p);
            }
        }

        // Clamp so overlapping beats or Gaussian tails stay within [0, 1]
        wave = Math.clamp(wave, 0.0, 1.0);

        double pressure = v.diasIbp() + (v.sysIbp() - v.diasIbp()) * wave;
        return Math.min(yMax(), Math.max(yMin(), pressure));
    }

    private static double beatWave(double p) {
        double sysOffset = p - SYS_CENTER;
        double systolic = gaussian(sysOffset, sysOffset < 0 ? SYS_RISE : SYS_FALL);

        double dicOffset = p - DIC_CENTER;
        double dicrotic = DIC_AMP * gaussian(dicOffset, dicOffset < 0 ? DIC_RISE : DIC_FALL);

        return systolic + dicrotic;
    }

    private static double gaussian(double d, double sigma) {
        return Math.exp(-(d * d) / (2 * sigma * sigma));
    }
}
