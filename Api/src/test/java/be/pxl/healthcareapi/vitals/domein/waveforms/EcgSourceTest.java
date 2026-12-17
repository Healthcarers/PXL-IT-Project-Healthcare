package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class EcgSourceTest {

    private final EcgSource ecg = new EcgSource();

    private static VitalsSnapshot vitals(double hr) {
        return new VitalsSnapshot(hr, 98, 15, 38, 1.0, 120, 80, 37.0);
    }

    @Test
    void rPeakCountMatchesHeartRate() {
        VitalsSnapshot v = vitals(75);
        BeatTimeline beats = new BeatTimeline(1, 0);

        int peaks = 0;
        boolean above = false;
        for (double t = 0; t < 10_000; t += 4) {
            beats.extendTo(t, 75, RhythmType.SINUS);
            double s = ecg.valueAt(t, v, RhythmType.SINUS, beats);
            if (!above && s >= 0.5) { peaks++; above = true; }
            else if (above && s < 0.5) above = false;
        }

        assertThat(peaks).isBetween(12, 13);
    }

    @Test
    void rPeakHeightIsNearOne() {
        VitalsSnapshot v = vitals(75);
        BeatTimeline beats = new BeatTimeline(1, 0);

        double max = 0;
        for (double t = 0; t < 3_000; t += 1) {
            beats.extendTo(t, 75, RhythmType.SINUS);
            max = Math.max(max, ecg.valueAt(t, v, RhythmType.SINUS, beats));
        }

        assertThat(max).isCloseTo(1.0, within(0.05));
    }

    @Test
    void flatlineIsZero() {
        BeatTimeline beats = new BeatTimeline(1, 0);
        beats.extendTo(1_000, 0, RhythmType.SINUS);

        assertThat(ecg.valueAt(500, vitals(0), RhythmType.SINUS, beats)).isZero();
    }

    @Test
    void veryLowHeartRatePreservesFullPqrstWithoutClipping() {
        for (double hr : new double[]{1, 5, 10}) {
            VitalsSnapshot v = vitals(hr);
            BeatTimeline beats = new BeatTimeline(1, 0);
            beats.extendTo(1_200, hr, RhythmType.SINUS);

            double pWave = ecg.valueAt(0, v, RhythmType.SINUS, beats);
            double rPeak = ecg.valueAt(240, v, RhythmType.SINUS, beats);
            double tWave = ecg.valueAt(510, v, RhythmType.SINUS, beats);
            double beforeCutoff = ecg.valueAt(899, v, RhythmType.SINUS, beats);
            double afterCutoff = ecg.valueAt(901, v, RhythmType.SINUS, beats);

            assertThat(pWave).isCloseTo(0.15, within(0.02));
            assertThat(rPeak).isCloseTo(1.0, within(0.05));
            assertThat(tWave).isCloseTo(0.3, within(0.05));
            assertThat(Math.abs(beforeCutoff - afterCutoff)).isLessThan(0.001);
        }
    }

    @Test
    void capturedPacingProducesSpikeWideQrsAndSynchronizedIbpAndSpo2Pulses() {
        PacingState pacing = new PacingState(true, 70, 60);
        VitalsSnapshot effective = vitals(70);
        BeatTimeline beats = new BeatTimeline(1, 0);
        IbpSource ibp = new IbpSource();
        Spo2Source spo2 = new Spo2Source();

        double maxEcgAtSpike = Double.NEGATIVE_INFINITY;
        double maxEcgAtQrs = Double.NEGATIVE_INFINITY;
        double maxIbp = Double.NEGATIVE_INFINITY;
        double maxSpo2 = Double.NEGATIVE_INFINITY;
        for (double t = 0; t < 1_000; t += 1) {
            beats.extendTo(t, 70, RhythmType.SINUS, true);
            double e = ecg.valueAt(t, effective, RhythmType.SINUS, beats, pacing);
            if (t <= 4) maxEcgAtSpike = Math.max(maxEcgAtSpike, e);
            if (t >= 35 && t <= 45) maxEcgAtQrs = Math.max(maxEcgAtQrs, e);
            maxIbp = Math.max(maxIbp, ibp.valueAt(t, effective, RhythmType.SINUS, beats, pacing));
            maxSpo2 = Math.max(maxSpo2, spo2.valueAt(t, effective, RhythmType.SINUS, beats, pacing));
        }

        assertThat(maxEcgAtSpike).isGreaterThan(1.1);
        assertThat(maxEcgAtQrs).isGreaterThan(0.9);
        assertThat(maxIbp).isGreaterThan(115.0);
        assertThat(maxSpo2).isGreaterThan(0.8);
    }

    @Test
    void uncapturedPacingShowsSpikesOnAsystoleWithoutMechanicalPulse() {
        PacingState belowThreshold = new PacingState(true, 70, 30);
        VitalsSnapshot asystole = vitals(0);
        BeatTimeline beats = new BeatTimeline(1, 0);
        IbpSource ibp = new IbpSource();
        Spo2Source spo2 = new Spo2Source();

        double maxSpike = 0;
        double maxIbp = 0;
        double maxSpo2 = 0;
        for (double t = 0; t < 2_000; t += 2) {
            beats.extendTo(t, 0, RhythmType.SINUS, false);
            maxSpike = Math.max(maxSpike, ecg.valueAt(t, asystole, RhythmType.SINUS, beats, belowThreshold));
            maxIbp = Math.max(maxIbp, ibp.valueAt(t, asystole, RhythmType.SINUS, beats, belowThreshold));
            maxSpo2 = Math.max(maxSpo2, spo2.valueAt(t, asystole, RhythmType.SINUS, beats, belowThreshold));
        }

        assertThat(maxSpike).isGreaterThan(0.8);
        assertThat(maxIbp).isZero();
        assertThat(maxSpo2).isCloseTo(0.05, within(1e-9));
    }
}