package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class IbpSourceTest {

    private final IbpSource src = new IbpSource();
    private final VitalsSnapshot v = VitalsSnapshot.defaults();

    private static VitalsSnapshot withBp(double heartRate, double sys, double dia) {
        return new VitalsSnapshot(heartRate, 98, 15, 38, 1.0, sys, dia, 36.5);
    }

    private double rOffsetMs(VitalsSnapshot snap) {
        return 160.0 * Math.sqrt(src.periodMs(snap) / 1000.0);
    }

    private double sampleAtPhase(VitalsSnapshot snap, double phase) {
        BeatTimeline beats = new BeatTimeline(1, 0);
        double period = src.periodMs(snap);
        double t = period + rOffsetMs(snap) + phase * period;
        beats.extendTo(t, snap.heartRate(), RhythmType.SINUS);
        return src.valueAt(t, snap, RhythmType.SINUS, beats);
    }

    @Test
    void metadataMatchesContract() {
        assertThat(src.channel()).isEqualTo("ibp");
        assertThat(src.sampleRate()).isEqualTo(125);
        assertThat(src.unit()).isEqualTo("mmHg");
        assertThat(src.yMin()).isEqualTo(0);
        assertThat(src.yMax()).isEqualTo(300);
    }

    @Test
    void periodFollowsHeartRate() {
        assertThat(src.periodMs(withBp(60, 120, 80))).isCloseTo(1000, within(1e-9));
        assertThat(src.periodMs(withBp(120, 120, 80))).isCloseTo(500, within(1e-9));
    }

    @Test
    void systolicPeakMatchesSystolicPressure() {
        VitalsSnapshot snap = withBp(60, 120, 80);

        double peak = sampleAtPhase(snap, 0.15);

        assertThat(peak).isCloseTo(120, within(0.5));
    }

    @Test
    void troughMatchesDiastolicPressure() {
        VitalsSnapshot snap = withBp(60, 120, 80);

        double trough = sampleAtPhase(snap, 0.87);

        assertThat(trough).isCloseTo(80, within(0.5));
    }

    @Test
    void dicroticNotchSitsAboveDiastolicAndBelowSystolic() {
        VitalsSnapshot snap = withBp(60, 120, 80);

        double systolic = sampleAtPhase(snap, 0.15);
        double notch = sampleAtPhase(snap, 0.345);
        double dicrotic = sampleAtPhase(snap, 0.405);
        double diastolic = sampleAtPhase(snap, 0.87);

        assertThat(notch).isLessThan(systolic);
        assertThat(notch).isLessThan(dicrotic);
        assertThat(notch).isGreaterThan(diastolic);
    }

    @Test
    void valuesStayBetweenDiastolicAndSystolic() {
        VitalsSnapshot snap = withBp(60, 120, 80);
        BeatTimeline beats = new BeatTimeline(1, 0);

        for (double t = 0; t < 3 * src.periodMs(snap); t += 4) {
            beats.extendTo(t, snap.heartRate(), RhythmType.SINUS);
            assertThat(src.valueAt(t, snap, RhythmType.SINUS, beats)).isBetween(80.0, 120.0);
        }
    }

    @Test
    void cycleRepeatsEachBeat() {
        BeatTimeline beats = new BeatTimeline(1, 0);
        double period = src.periodMs(v);
        double first = period + rOffsetMs(v) + 250;
        double second = first + period;
        beats.extendTo(second, v.heartRate(), RhythmType.SINUS);

        assertThat(src.valueAt(first, v, RhythmType.SINUS, beats))
                .isCloseTo(src.valueAt(second, v, RhythmType.SINUS, beats), within(1e-9));
    }

    @Test
    void shapeScalesInTimeWithHeartRate() {
        VitalsSnapshot fast = withBp(120, 120, 80);

        assertThat(sampleAtPhase(fast, 0.345))
                .isCloseTo(sampleAtPhase(v, 0.345), within(1e-6));
    }

    @Test
    void changingVitalsChangesTraceHeight() {
        VitalsSnapshot high = withBp(60, 140, 90);

        assertThat(sampleAtPhase(high, 0.15)).isCloseTo(140, within(0.5));
        assertThat(sampleAtPhase(high, 0.87)).isCloseTo(90, within(0.5));
    }

    @Test
    void scenarioPressureAboveLiveUpdateLimitIsNotClipped() {
        VitalsSnapshot extreme = withBp(60, 275, 160);

        assertThat(sampleAtPhase(extreme, 0.15)).isCloseTo(275, within(0.5));
        assertThat(sampleAtPhase(extreme, 0.87)).isCloseTo(160, within(0.5));
    }

    @Test
    void flatlineReturnsZero() {
        VitalsSnapshot flatline = withBp(0, 120, 80);
        BeatTimeline beats = new BeatTimeline(1, 0);
        beats.extendTo(1_000, 0, RhythmType.SINUS);

        assertThat(src.valueAt(500, flatline, RhythmType.SINUS, beats)).isZero();
    }

    @Test
    void pulseCountMatchesHeartRate() {
        VitalsSnapshot snap = withBp(75, 120, 80);
        BeatTimeline beats = new BeatTimeline(1, 0);

        int peaks = 0;
        boolean above = false;
        for (double t = 0; t < 10_000; t += 4) {
            beats.extendTo(t, 75, RhythmType.SINUS);
            double s = src.valueAt(t, snap, RhythmType.SINUS, beats);
            if (!above && s >= 110) { peaks++; above = true; }
            else if (above && s < 95) above = false;
        }

        assertThat(peaks).isBetween(12, 13);
    }

    @Test
    void systolicPeakFollowsEcgRPeakOnSharedTimeline() {
        VitalsSnapshot snap = withBp(75, 120, 80);
        BeatTimeline beats = new BeatTimeline(1, 0);
        EcgSource ecg = new EcgSource();

        double ecgPeakTime = 0, ibpPeakTime = 0;
        double ecgMax = Double.NEGATIVE_INFINITY, ibpMax = Double.NEGATIVE_INFINITY;

        for (double t = 0; t < 600; t += 1) {
            beats.extendTo(t, snap.heartRate(), RhythmType.SINUS);
            double e = ecg.valueAt(t, snap, RhythmType.SINUS, beats);
            double i = src.valueAt(t, snap, RhythmType.SINUS, beats);
            if (e > ecgMax) { ecgMax = e; ecgPeakTime = t; }
            if (i > ibpMax) { ibpMax = i; ibpPeakTime = t; }
        }

        assertThat(ibpPeakTime).isGreaterThan(ecgPeakTime);
    }

    @Test
    void veryLowHeartRateProducesCompletePulseWithoutCutoff() {
        VitalsSnapshot snap = withBp(1, 120, 80);
        BeatTimeline beats = new BeatTimeline(1, 0);
        beats.extendTo(4_000, 1, RhythmType.SINUS);

        double max = Double.NEGATIVE_INFINITY;
        for (double t = 0; t < 3_000; t += 4) {
            max = Math.max(max, src.valueAt(t, snap, RhythmType.SINUS, beats));
        }

        assertThat(max).isCloseTo(120, within(0.5));
        assertThat(src.valueAt(3_500, snap, RhythmType.SINUS, beats)).isCloseTo(80, within(0.5));
    }

    @Test
    void asystoleReturnsZero() {
        VitalsSnapshot snap = withBp(75, 120, 80);
        BeatTimeline beats = new BeatTimeline(1, 0);
        beats.extendTo(1_000, 75, RhythmType.SINUS);

        assertThat(src.valueAt(300, snap, RhythmType.ASYSTOLE, beats)).isZero();
    }
}
