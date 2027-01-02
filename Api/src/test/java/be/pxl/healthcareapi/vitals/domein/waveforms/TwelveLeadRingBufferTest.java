package be.pxl.healthcareapi.vitals.domein.waveforms;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TwelveLeadRingBufferTest {

    @Test
    void wrapsChronologicallyDerivesLimbLeadsAndComputesMeanHeartRate() {
        TwelveLeadRingBuffer buffer = new TwelveLeadRingBuffer();
        assertThat(buffer.isEmpty()).isTrue();

        // Write 3000 samples (wrapping past CAPACITY = 2500 by 500 samples)
        // First 1750 samples have lead I = 0.2, lead II = 0.8, HR = 80
        // Last 1250 samples (second half of retained 2500) are flatline 0.0, HR = 0
        double[] active = {0.2, 0.8, -0.5, -0.6, 0.1, 1.2, 1.0, 0.7};
        double[] flat = {0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0};

        for (int n = 0; n < 1750; n++) {
            buffer.record(active, 80.0);
        }
        for (int n = 0; n < 1250; n++) {
            buffer.record(flat, 0.0);
        }

        assertThat(buffer.isEmpty()).isFalse();
        assertThat(buffer.size()).isEqualTo(2500);

        var response = buffer.snapshot(Instant.parse("2027-01-02T02:00:00Z"));
        assertThat(response.heartRate()).isEqualTo(40.0); // 1250 @ 80 bpm + 1250 @ 0 bpm

        // First half (indices 0..1249) retains the active values with derived limb leads
        assertThat(response.leads().get("I")[0]).isEqualTo(0.2);
        assertThat(response.leads().get("II")[0]).isEqualTo(0.8);
        assertThat(response.leads().get("III")[0]).isCloseTo(0.6, within(0.001));
        assertThat(response.leads().get("aVR")[0]).isCloseTo(-0.5, within(0.001));
        assertThat(response.leads().get("aVL")[0]).isCloseTo(-0.2, within(0.001));
        assertThat(response.leads().get("aVF")[0]).isCloseTo(0.7, within(0.001));
        assertThat(response.leads().get("V4")[1249]).isEqualTo(1.2);

        // Second half (indices 1250..2499) is flatline
        assertThat(response.leads().get("II")[1250]).isZero();
        assertThat(response.leads().get("II")[2499]).isZero();
        assertThat(response.leads().get("V4")[2499]).isZero();
    }
}
