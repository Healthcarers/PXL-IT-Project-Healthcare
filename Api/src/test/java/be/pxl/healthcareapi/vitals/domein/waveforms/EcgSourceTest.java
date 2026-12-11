package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.domein.waveforms.EcgSource;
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
}