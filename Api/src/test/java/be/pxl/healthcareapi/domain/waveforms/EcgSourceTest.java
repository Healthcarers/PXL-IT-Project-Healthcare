package be.pxl.healthcareapi.domain.waveforms;

import be.pxl.healthcareapi.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.domein.waveforms.EcgSource;
import be.pxl.healthcareapi.domein.VitalsSnapshot;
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
        beats.extendTo(10_000, 75);

        int peaks = 0;
        boolean above = false;
        for (double t = 0; t < 10_000; t += 4) {
            double s = ecg.valueAt(t, v, beats);
            if (!above && s >= 0.5) { peaks++; above = true; }
            else if (above && s < 0.5) above = false;
        }

        assertThat(peaks).isBetween(12, 13);
    }

    @Test
    void rPeakHeightIsNearOne() {
        VitalsSnapshot v = vitals(75);
        BeatTimeline beats = new BeatTimeline(1, 0);
        beats.extendTo(3_000, 75);

        double max = 0;
        for (double t = 0; t < 3_000; t += 1) {
            max = Math.max(max, ecg.valueAt(t, v, beats));
        }

        assertThat(max).isCloseTo(1.0, within(0.05));
    }

    @Test
    void flatlineIsZero() {
        BeatTimeline beats = new BeatTimeline(1, 0);
        beats.extendTo(1_000, 0);

        assertThat(ecg.valueAt(500, vitals(0), beats)).isZero();
    }
}