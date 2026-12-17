package be.pxl.healthcareapi.vitals.domein.rhythm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public final class BeatTimeline {
    /** How far ahead of the sample clock beats are generated, so P waves start before their onset. */
    public static final double LOOKAHEAD_MS = 300;

    private static final double KEEP_MS = 10_000;
    private static final double DEFAULT_JITTER = 0.02;

    private final Random random;
    private final double jitterFraction;
    private final List<Beat> beats = new ArrayList<>();
    private double nextOnsetMs = 0;

    public BeatTimeline(long seed) {
        this(seed, DEFAULT_JITTER);
    }

    /** Use a jitter of 0 in tests for exact beat spacing. */
    public BeatTimeline(long seed, double jitterFraction) {
        this.random = new Random(seed);
        this.jitterFraction = jitterFraction;
    }

    public void startAt(double tMs) {
        beats.clear();
        nextOnsetMs = tMs;
    }

    /**
     * Generates beats up to tMs + LOOKAHEAD_MS. At heart rate 0 no beats are added,
     * and the next onset is moved to the present, so a resumed rhythm starts cleanly
     * instead of catching up on the paused time.
     */
    public void extendTo(double tMs, double heartRate) {
        extendTo(tMs, heartRate, RhythmType.SINUS);
    }

    public void extendTo(double tMs, double heartRate, RhythmType rhythm) {
        extendTo(tMs, heartRate, rhythm, false);
    }

    public void extendTo(double tMs, double heartRate, RhythmType rhythm, boolean paced) {
        double horizon = tMs + LOOKAHEAD_MS;

        if (heartRate <= 0) {
            nextOnsetMs = Math.max(nextOnsetMs, horizon);
            beats.removeIf(b -> b.onsetMs() < tMs - KEEP_MS);
            return;
        }

        double rr = 60000.0 / heartRate;
        double effectiveJitter = paced ? 0.0 : jitterFraction;
        double maxNext = beats.isEmpty()
                ? horizon
                : Math.max(horizon, beats.getLast().onsetMs() + rr * (1 + effectiveJitter));
        if (nextOnsetMs > maxNext) {
            nextOnsetMs = maxNext;
        }
        while (nextOnsetMs <= horizon) {
            beats.add(new Beat(nextOnsetMs, rr, paced));
            nextOnsetMs += rr * (1 + effectiveJitter * (2 * random.nextDouble() - 1));
        }
        beats.removeIf(b -> b.onsetMs() < tMs - KEEP_MS);
    }

    public List<Beat> beats() {
        return Collections.unmodifiableList(beats);
    }
}
