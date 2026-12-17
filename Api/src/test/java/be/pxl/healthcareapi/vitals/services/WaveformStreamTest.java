package be.pxl.healthcareapi.vitals.services;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.waveforms.EcgSource;
import be.pxl.healthcareapi.vitals.domein.waveforms.Etco2Source;
import be.pxl.healthcareapi.vitals.domein.waveforms.IbpSource;
import be.pxl.healthcareapi.vitals.domein.waveforms.Spo2Source;
import be.pxl.healthcareapi.vitals.domein.waveforms.WaveformSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WaveformStreamTest {

    private static VitalsSnapshot vitals(double heartRate, double respRate) {
        return new VitalsSnapshot(heartRate, 98, respRate, 38, 1.0, 120, 80, 36.5);
    }

    private static double maxSampleJumpDuringRamp(
            WaveformSource source,
            VitalsSnapshot start,
            VitalsSnapshot goal,
            int warmupSamples,
            int rampTicks
    ) {
        WaveformStream stream = new WaveformStream(source);
        double prev = Double.NaN;
        for (int i = 0; i < warmupSamples; i++) {
            prev = stream.nextSample(start);
        }

        int samplesPerTick = Math.max(1, source.sampleRate() / 10);
        VitalsSnapshot current = start;
        double maxJump = 0.0;

        for (int tick = 0; tick < rampTicks; tick++) {
            current = VitalsRampService.step(current, goal);
            for (int s = 0; s < samplesPerTick; s++) {
                double sample = stream.nextSample(current);
                if (!Double.isNaN(prev)) {
                    maxJump = Math.max(maxJump, Math.abs(sample - prev));
                }
                prev = sample;
            }
        }
        return maxJump;
    }

    @Test
    void etco2RemainsSmoothWhenRampingThroughLowRespirationRates() {
        Etco2Source etco2 = new Etco2Source();

        // Advance into the breath downstroke/plateau before ramping down (10 -> 2 /min)
        double maxDownJump = maxSampleJumpDuringRamp(
                etco2, vitals(75, 10), vitals(75, 2), 270, 85);
        // Advance into the plateau of a slow breath before ramping up (2 -> 10 /min)
        double maxUpJump = maxSampleJumpDuringRamp(
                etco2, vitals(75, 2), vitals(75, 10), 1200, 85);

        assertThat(maxDownJump).isLessThan(3.0);
        assertThat(maxUpJump).isLessThan(3.0);
    }

    @Test
    void ibpRemainsSmoothWhenRampingThroughLowHeartRates() {
        IbpSource ibp = new IbpSource();

        double maxDownJump = maxSampleJumpDuringRamp(
                ibp, vitals(30, 15), vitals(5, 15), 88, 60);
        double maxUpJump = maxSampleJumpDuringRamp(
                ibp, vitals(5, 15), vitals(30, 15), 750, 60);

        assertThat(maxDownJump).isLessThan(2.0);
        assertThat(maxUpJump).isLessThan(2.0);
    }

    @Test
    void spo2RemainsSmoothWhenRampingThroughLowHeartRates() {
        Spo2Source spo2 = new Spo2Source();

        double maxDownJump = maxSampleJumpDuringRamp(
                spo2, vitals(30, 15), vitals(5, 15), 88, 60);
        double maxUpJump = maxSampleJumpDuringRamp(
                spo2, vitals(5, 15), vitals(30, 15), 750, 60);

        assertThat(maxDownJump).isLessThan(0.06);
        assertThat(maxUpJump).isLessThan(0.06);
    }

    @Test
    void ecgDoesNotTeleportMidBeatWhenRampingThroughLowHeartRates() {
        EcgSource ecg = new EcgSource();

        double maxDownJump = maxSampleJumpDuringRamp(
                ecg, vitals(30, 15), vitals(5, 15), 25, 60);
        double maxUpJump = maxSampleJumpDuringRamp(
                ecg, vitals(5, 15), vitals(30, 15), 1500, 60);

        assertThat(maxDownJump).isLessThan(0.45);
        assertThat(maxUpJump).isLessThan(0.45);
    }

    @Test
    void flatlineAndApneaSnapImmediatelyWithoutSmoothingDelay() {
        WaveformStream ecgStream = new WaveformStream(new EcgSource());
        WaveformStream etco2Stream = new WaveformStream(new Etco2Source());

        VitalsSnapshot active = vitals(75, 15);
        for (int i = 0; i < 40; i++) {
            ecgStream.nextSample(active);
            etco2Stream.nextSample(active);
        }

        assertThat(ecgStream.nextSample(vitals(0, 15))).isZero();
        assertThat(etco2Stream.nextSample(vitals(75, 0))).isZero();

        // Recovery from flatline immediately resumes valid finite samples
        assertThat(ecgStream.nextSample(vitals(75, 15))).isFinite();
        assertThat(etco2Stream.nextSample(vitals(75, 15))).isFinite();
    }
}
