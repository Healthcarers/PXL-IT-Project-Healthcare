package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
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
    void asystoleIsAlwaysFlatline() {
        BeatTimeline beats = new BeatTimeline(1, 0);
        beats.extendTo(1_000, 75, RhythmType.SINUS);

        assertThat(ecg.valueAt(160, vitals(75), RhythmType.ASYSTOLE, beats)).isZero();
        assertThat(ecg.valueAt(160, vitals(0), RhythmType.ASYSTOLE, beats)).isZero();
    }
}