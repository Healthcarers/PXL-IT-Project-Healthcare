package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import org.springframework.stereotype.Component;

@Component
public class Etco2Source implements WaveformSource {
    private static final double PHASE_I_START = 0.30;
    private static final double PHASE_II_START = 0.36;
    private static final double PLATEAU_START = 0.46;
    private static final double DOWNSTROKE_START = 0.92;

    private static final double PHASE_I_LEVEL = 0.08;     // fraction of ETCO2 at the end of phase I
    private static final double PHASE_II_CURVE = 1.6;     // >1 makes the rise steepen toward the corner
    private static final double PLATEAU_SLOPE = 0.10;     // plateau climbs this fraction of ETCO2, ending at ETCO2
    private static final double CARDIOGENIC_MMHG = 0.8;   // heartbeat ripple on the plateau
    private static final double CORNER_ROUNDING = 0.04;   // half-width of the blend zone, as a fraction of the cycle

    @Override public String channel() { return "etco2"; }
    @Override public int sampleRate() { return 50; }
    @Override public String unit() { return "mmHg"; }
    @Override public double yMin() { return 0; }
    @Override public double yMax() { return 100; }

    @Override
    public double periodMs(VitalsSnapshot v) {
        return v.respRate() > 0 ? 60000.0 / v.respRate() : 1000;
    }

    @Override
    public double valueAt(double cycleMs, VitalsSnapshot v) {
        if (v.respRate() <= 0) return 0;

        double e = v.etco2();
        double p = cycleMs / periodMs(v);
        p -= Math.floor(p);

        if (p < PHASE_I_START) {
            return 0.0;
        }
        if (p < PHASE_II_START) {
            // Phase I: eases off the baseline with zero slope at both ends
            double t = (p - PHASE_I_START) / (PHASE_II_START - PHASE_I_START);
            return e * PHASE_I_LEVEL * smoothstep(t);
        }

        double blendStart = PLATEAU_START - CORNER_ROUNDING;
        double blendEnd = PLATEAU_START + CORNER_ROUNDING;

        if (p < blendStart) {
            return expiratoryUpstroke(p, e);
        }
        if (p < blendEnd) {
            // Both curves meet at the plateau start value, so the blend is continuous.
            // The weight eases in and out, so the slope changes gradually across the corner.
            double w = smoothstep((p - blendStart) / (blendEnd - blendStart));
            return (1 - w) * expiratoryUpstroke(p, e) + w * plateau(p, e, v);
        }
        if (p < DOWNSTROKE_START) {
            return plateau(p, e, v);
        }

        // Downstroke: starts from the measured value and falls back to baseline
        double t = (p - DOWNSTROKE_START) / (1.0 - DOWNSTROKE_START);
        return e * (1 - smoothstep(t));
    }

    /**
     * Steep, convex rise from the phase I level up to the plateau start value.
     * Holds that value after PLATEAU_START, so it never overshoots.
     */
    private static double expiratoryUpstroke(double p, double e) {
        double base = e * PHASE_I_LEVEL;
        double plateauStart = e * (1 - PLATEAU_SLOPE);
        double t = Math.clamp((p - PHASE_II_START) / (PLATEAU_START - PHASE_II_START), 0, 1);
        return base + (plateauStart - base) * Math.pow(t, PHASE_II_CURVE);
    }

    /**
     * Alveolar plateau. Holds the plateau start value until PLATEAU_START, then climbs
     * to the measured value. The ripple is zero at both ends, so it doesn't add a step.
     */
    private double plateau(double p, double e, VitalsSnapshot v) {
        double plateauStart = e * (1 - PLATEAU_SLOPE);
        double t = Math.clamp((p - PLATEAU_START) / (DOWNSTROKE_START - PLATEAU_START), 0, 1);

        double ripple = 0.0;
        if (v.heartRate() > 0) {
            double beatsPerBreath = v.heartRate() / v.respRate();
            ripple = CARDIOGENIC_MMHG
                    * Math.sin(2 * Math.PI * beatsPerBreath * p)
                    * Math.sin(Math.PI * t);
        }

        double value = plateauStart + (e - plateauStart) * t + ripple;
        return Math.clamp(value, 0.0, e);
    }

    private static double smoothstep(double t) {
        double x = Math.clamp(t, 0, 1);
        return x * x * (3 - 2 * x);
    }
}