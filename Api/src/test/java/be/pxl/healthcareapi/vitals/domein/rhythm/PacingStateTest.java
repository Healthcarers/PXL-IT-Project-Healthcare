package be.pxl.healthcareapi.vitals.domein.rhythm;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PacingStateTest {

    @Test
    void acceptsBoundaryRatesAndCurrentsAndRejectsOutOfRangeValues() {
        assertThat(new PacingState(true, 30, 0).currentMa()).isZero();
        assertThat(new PacingState(true, 180, 100).currentMa()).isEqualTo(100);

        assertThatThrownBy(() -> new PacingState(true, 70, -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("0 en 100 mA");
        assertThatThrownBy(() -> new PacingState(true, 70, 101))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("0 en 100 mA");

        assertThatThrownBy(() -> new PacingState(true, 29, 50))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("30 en 180 ppm");
        assertThatThrownBy(() -> new PacingState(true, 181, 50))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("30 en 180 ppm");
    }

    @Test
    void enforcesDemandCaptureThresholdAndSpikesBehavior() {
        PacingState off = PacingState.OFF;
        assertThat(off.hasCapture(0)).isFalse();
        assertThat(off.emitsUncapturedSpikes(0)).isFalse();
        assertThat(off.effectiveHeartRate(35)).isEqualTo(35.0);

        PacingState zeroCurrent = new PacingState(true, 70, 0);
        assertThat(zeroCurrent.hasCapture(35)).isFalse();
        assertThat(zeroCurrent.emitsUncapturedSpikes(35)).isFalse();
        assertThat(zeroCurrent.effectiveHeartRate(35)).isEqualTo(35.0);

        PacingState belowThreshold = new PacingState(true, 70, 49);
        assertThat(belowThreshold.hasCapture(35)).isFalse();
        assertThat(belowThreshold.emitsUncapturedSpikes(35)).isTrue();
        assertThat(belowThreshold.effectiveHeartRate(35)).isEqualTo(35.0);

        PacingState capturing = new PacingState(true, 70, 50);
        assertThat(capturing.hasCapture(35)).isTrue();
        assertThat(capturing.hasCapture(0)).isTrue();
        assertThat(capturing.emitsUncapturedSpikes(35)).isFalse();
        assertThat(capturing.effectiveHeartRate(35)).isEqualTo(70.0);
        assertThat(capturing.effectiveHeartRate(0)).isEqualTo(70.0);

        // Demand pacing wordt geïnhibeerd als het eigen hartritme minstens even snel is
        assertThat(capturing.hasCapture(70)).isFalse();
        assertThat(capturing.hasCapture(95)).isFalse();
        assertThat(capturing.emitsUncapturedSpikes(95)).isFalse();
        assertThat(capturing.effectiveHeartRate(95)).isEqualTo(95.0);
        assertThat(belowThreshold.emitsUncapturedSpikes(80)).isFalse();
    }
}
