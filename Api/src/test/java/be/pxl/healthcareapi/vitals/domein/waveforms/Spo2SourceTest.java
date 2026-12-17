package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class Spo2SourceTest {

    private final Spo2Source src = new Spo2Source();
    private final VitalsSnapshot v = new VitalsSnapshot(60, 98, 15, 38, 1.0, 120, 80, 36.5);

    private double delayMs(VitalsSnapshot snap) {
        return 160.0 * Math.sqrt(src.periodMs(snap) / 1000.0) + 80.0;
    }

    private double sampleAtPhase(VitalsSnapshot snap, double phase) {
        BeatTimeline beats = new BeatTimeline(1, 0);
        double period = src.periodMs(snap);
        double t = period + delayMs(snap) + phase * period;
        beats.extendTo(t, snap.heartRate(), RhythmType.SINUS);
        return src.valueAt(t, snap, RhythmType.SINUS, beats);
    }

    @Test
    void metadataMatchesContract() {
        assertThat(src.channel()).isEqualTo("spo2");
        assertThat(src.sampleRate()).isEqualTo(125);
        assertThat(src.unit()).isEqualTo("a.u.");
        assertThat(src.yMin()).isEqualTo(0);
        assertThat(src.yMax()).isEqualTo(1);
    }

    @Test
    void periodFollowsHeartRate() {
        assertThat(src.periodMs(v)).isCloseTo(1000, within(1e-9));
        assertThat(src.periodMs(new VitalsSnapshot(120, 98, 15, 38, 1.0, 120, 80, 36.5))).isCloseTo(500, within(1e-9));
    }

    @Test
    void valuesStayWithinDisplayRange() {
        BeatTimeline beats = new BeatTimeline(1, 0);
        for (double t = 0; t < 3 * src.periodMs(v); t += 4) {
            beats.extendTo(t, v.heartRate(), RhythmType.SINUS);
            assertThat(src.valueAt(t, v, RhythmType.SINUS, beats)).isBetween(src.yMin(), src.yMax());
        }
    }

    @Test
    void valuesStayWithinDisplayRangeAtHighAmpScale() {
        VitalsSnapshot highGain = new VitalsSnapshot(60, 98, 15, 38, 3.0, 120, 80, 36.5);
        BeatTimeline beats = new BeatTimeline(1, 0);

        for (double t = 0; t < 3 * src.periodMs(highGain); t += 4) {
            beats.extendTo(t, highGain.heartRate(), RhythmType.SINUS);
            assertThat(src.valueAt(t, highGain, RhythmType.SINUS, beats)).isBetween(src.yMin(), src.yMax());
        }
    }

    @Test
    void systolicPeakOccursNearExpectedPosition() {
        double expected = delayMs(v) + 0.18 * src.periodMs(v);
        assertThat(findPeakMsInFirstBeat(v)).isCloseTo(expected, within(10.0));
    }

    @Test
    void dicroticNotchSitsBetweenSystolicPeakAndDiastolicWave() {
        double systolic = sampleAtPhase(v, 0.18);
        double notch = sampleAtPhase(v, 0.34);
        double diastolic = sampleAtPhase(v, 0.42);

        assertThat(notch).isLessThan(systolic);
        assertThat(notch).isLessThan(diastolic);
    }

    @Test
    void cycleRepeatsEachBeat() {
        BeatTimeline beats = new BeatTimeline(1, 0);
        double period = src.periodMs(v);
        double first = period + delayMs(v) + 250;
        double second = first + period;
        beats.extendTo(second, v.heartRate(), RhythmType.SINUS);

        assertThat(src.valueAt(first, v, RhythmType.SINUS, beats))
                .isCloseTo(src.valueAt(second, v, RhythmType.SINUS, beats), within(1e-9));
    }

    @Test
    void shapeScalesInTimeWithHeartRate() {
        VitalsSnapshot fast = new VitalsSnapshot(120, 98, 15, 38, 1.0, 120, 80, 36.5);

        assertThat(sampleAtPhase(fast, 0.34))
                .isCloseTo(sampleAtPhase(v, 0.34), within(1e-6));
    }

    @Test
    void ampScaleChangesPeakHeight() {
        VitalsSnapshot half = new VitalsSnapshot(60, 98, 15, 38, 0.5, 120, 80, 36.5);

        double full = sampleAtPhase(v, 0.18) - 0.05;
        double scaled = sampleAtPhase(half, 0.18) - 0.05;

        assertThat(scaled).isCloseTo(full * 0.5, within(0.01));
    }

    @Test
    void highAmpScaleClipsPeakAtDisplayMaximum() {
        VitalsSnapshot highGain = new VitalsSnapshot(60, 98, 15, 38, 3.0, 120, 80, 36.5);

        assertThat(sampleAtPhase(highGain, 0.18)).isEqualTo(src.yMax());
    }

    @Test
    void peakScalesDownAtLowSpo2() {
        double normalPeak = sampleAtPhase(v, 0.18);
        double midLowPeak = sampleAtPhase(new VitalsSnapshot(60, 50, 15, 38, 1.0, 120, 80, 36.5), 0.18);
        double veryLowPeak = sampleAtPhase(new VitalsSnapshot(60, 20, 15, 38, 1.0, 120, 80, 36.5), 0.18);
        double zeroPeak = sampleAtPhase(new VitalsSnapshot(60, 0, 15, 38, 1.0, 120, 80, 36.5), 0.18);

        assertThat(midLowPeak).isLessThan(normalPeak);
        assertThat(veryLowPeak).isLessThan(midLowPeak);
        assertThat(zeroPeak).isLessThan(veryLowPeak);
    }

    @Test
    void flatlineReturnsBaseline() {
        VitalsSnapshot flatline = new VitalsSnapshot(0, 98, 15, 38, 1.0, 120, 80, 36.5);
        BeatTimeline beats = new BeatTimeline(1, 0);
        beats.extendTo(1_000, 0, RhythmType.SINUS);

        assertThat(src.valueAt(500, flatline, RhythmType.SINUS, beats)).isCloseTo(0.05, within(1e-9));
    }

    @Test
    void pulseCountMatchesHeartRate() {
        VitalsSnapshot snap = new VitalsSnapshot(75, 98, 15, 38, 1.0, 120, 80, 36.5);
        BeatTimeline beats = new BeatTimeline(1, 0);

        int peaks = 0;
        boolean above = false;
        for (double t = 0; t < 10_000; t += 4) {
            beats.extendTo(t, 75, RhythmType.SINUS);
            double s = src.valueAt(t, snap, RhythmType.SINUS, beats);
            if (!above && s >= 0.6) { peaks++; above = true; }
            else if (above && s < 0.4) above = false;
        }

        assertThat(peaks).isBetween(12, 13);
    }

    @Test
    void systolicPeakFollowsEcgRPeakAndIbpSystolicPeak() {
        VitalsSnapshot snap = VitalsSnapshot.defaults();
        BeatTimeline beats = new BeatTimeline(1, 0);
        EcgSource ecg = new EcgSource();
        IbpSource ibp = new IbpSource();

        double ecgPeakTime = 0, ibpPeakTime = 0, spo2PeakTime = 0;
        double ecgMax = Double.NEGATIVE_INFINITY, ibpMax = Double.NEGATIVE_INFINITY, spo2Max = Double.NEGATIVE_INFINITY;

        for (double t = 0; t < 700; t += 1) {
            beats.extendTo(t, snap.heartRate(), RhythmType.SINUS);
            double e = ecg.valueAt(t, snap, RhythmType.SINUS, beats);
            double i = ibp.valueAt(t, snap, RhythmType.SINUS, beats);
            double s = src.valueAt(t, snap, RhythmType.SINUS, beats);
            if (e > ecgMax) { ecgMax = e; ecgPeakTime = t; }
            if (i > ibpMax) { ibpMax = i; ibpPeakTime = t; }
            if (s > spo2Max) { spo2Max = s; spo2PeakTime = t; }
        }

        assertThat(ibpPeakTime).isGreaterThan(ecgPeakTime);
        assertThat(spo2PeakTime).isGreaterThan(ibpPeakTime);
    }

    @Test
    void veryLowHeartRateProducesCompletePulseWithoutCutoff() {
        VitalsSnapshot snap = new VitalsSnapshot(1, 98, 15, 38, 1.0, 120, 80, 36.5);
        BeatTimeline beats = new BeatTimeline(1, 0);
        beats.extendTo(4_000, 1, RhythmType.SINUS);

        double max = Double.NEGATIVE_INFINITY;
        for (double t = 0; t < 3_000; t += 4) {
            max = Math.max(max, src.valueAt(t, snap, RhythmType.SINUS, beats));
        }

        assertThat(max).isGreaterThan(0.85);
        assertThat(src.valueAt(3_500, snap, RhythmType.SINUS, beats)).isCloseTo(0.05, within(0.01));
    }

    @Test
    void asystoleReturnsBaseline() {
        BeatTimeline beats = new BeatTimeline(1, 0);
        beats.extendTo(1_000, 60, RhythmType.SINUS);

        assertThat(src.valueAt(420, v, RhythmType.ASYSTOLE, beats)).isCloseTo(0.05, within(1e-9));
    }

    private double findPeakMsInFirstBeat(VitalsSnapshot snap) {
        BeatTimeline beats = new BeatTimeline(1, 0);
        double start = delayMs(snap);
        double end = start + src.periodMs(snap);
        double bestTime = start;
        double bestValue = Double.NEGATIVE_INFINITY;
        for (double t = start; t < end; t += 1) {
            beats.extendTo(t, snap.heartRate(), RhythmType.SINUS);
            double value = src.valueAt(t, snap, RhythmType.SINUS, beats);
            if (value > bestValue) {
                bestValue = value;
                bestTime = t;
            }
        }
        return bestTime;
    }
}
