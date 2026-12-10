package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import org.springframework.stereotype.Component;

@Component
public class Spo2Source implements WaveformSource {

    // Systolic peak, as a fraction of the cycle
    private static final double SYS_CENTER = 0.18;
    private static final double SYS_RISE = 0.07;   // steep upstroke
    private static final double SYS_FALL = 0.09;   // quick decline to the notch

    // Diastolic (reflected) wave, as a fraction of the cycle
    private static final double DIC_CENTER = 0.42;
    private static final double DIC_AMP = 0.5;
    private static final double DIC_SIGMA = 0.07;

    // Display mapping
    private static final double BASELINE = 0.05;
    private static final double GAIN = 0.85;

    // Perfusion: pulse amplitude at SpO2 of 100 and at the lowest SpO2 we simulate
    private static final double FULL_PERFUSION_SPO2 = 98;
    private static final double MIN_SPO2 = 0;
    private static final double MIN_PERFUSION = 0;

    @Override public String channel() { return "spo2"; }
    @Override public int sampleRate() { return 125; }
    @Override public String unit() { return "a.u."; }
    @Override public double yMin() { return 0; }
    @Override public double yMax() { return 1; }

    @Override
    public double periodMs(VitalsSnapshot v) {
        return v.heartRate() > 0 ? 60000.0 / v.heartRate() : 1000;
    }

    @Override
    public double valueAt(double cycleMs, VitalsSnapshot v) {
        if (v.heartRate() <= 0) return BASELINE;
        double p = cycleMs / periodMs(v);

        double sysOffset = wrap(p - SYS_CENTER);
        double systolic = gaussian(sysOffset, sysOffset < 0 ? SYS_RISE : SYS_FALL);
        double diastolic = DIC_AMP * gaussian(wrap(p - DIC_CENTER), DIC_SIGMA);

        double pulse = GAIN * perfusion(v.spo2()) * v.ampScale() * (systolic + diastolic);
        return Math.clamp(BASELINE + pulse, yMin(), yMax());
    }

    /** 1.0 at or above FULL_PERFUSION_SPO2, falling linearly to MIN_PERFUSION at MIN_SPO2. */
    private static double perfusion(double spo2) {
        double t = (spo2 - MIN_SPO2) / (FULL_PERFUSION_SPO2 - MIN_SPO2);
        return MIN_PERFUSION + (1 - MIN_PERFUSION) * Math.clamp(t, 0, 1);
    }

    private static double gaussian(double d, double sigma) {
        return Math.exp(-(d * d) / (2 * sigma * sigma));
    }

    private static double wrap(double d) {
        return d - Math.rint(d);
    }
}