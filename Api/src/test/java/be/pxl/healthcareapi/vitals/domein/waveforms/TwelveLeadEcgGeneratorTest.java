package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TwelveLeadEcgGeneratorTest {

    private final TwelveLeadEcgGenerator generator = new TwelveLeadEcgGenerator();

    @Test
    void sinusCaptureProducesAll12LeadsWithExactEinthovenAndGoldbergerRelations() {
        VitalsSnapshot vitals = VitalsSnapshot.defaults().withHeartRate(75.0);
        Instant capturedAt = Instant.parse("2027-01-02T01:30:00Z");

        var response = generator.generate(vitals, RhythmType.SINUS, 42L, capturedAt);

        assertThat(response.sampleRate()).isEqualTo(250);
        assertThat(response.durationSeconds()).isEqualTo(10.0);
        assertThat(response.heartRate()).isEqualTo(75.0);
        assertThat(response.capturedAt()).isEqualTo("2027-01-02T01:30:00Z");
        assertThat(response.leads().keySet()).containsExactly(
                "I", "II", "III", "aVR", "aVL", "aVF", "V1", "V2", "V3", "V4", "V5", "V6"
        );

        for (double[] samples : response.leads().values()) {
            assertThat(samples).hasSize(2500);
        }

        double[] i = response.leads().get("I");
        double[] ii = response.leads().get("II");
        double[] iii = response.leads().get("III");
        double[] avr = response.leads().get("aVR");
        double[] avl = response.leads().get("aVL");
        double[] avf = response.leads().get("aVF");

        for (int n = 0; n < 2500; n++) {
            assertThat(iii[n]).isCloseTo(ii[n] - i[n], within(0.002));
            assertThat(avr[n]).isCloseTo(-(i[n] + ii[n]) / 2.0, within(0.002));
            assertThat(avl[n]).isCloseTo(i[n] - ii[n] / 2.0, within(0.002));
            assertThat(avf[n]).isCloseTo(ii[n] - i[n] / 2.0, within(0.002));
            assertThat(avr[n] + avl[n] + avf[n]).isCloseTo(0.0, within(0.003));
        }
    }

    @Test
    void sinusLeadsMatchExpectedClinicalPolaritiesAndPrecordialProgression() {
        var response = generator.generate(VitalsSnapshot.defaults().withHeartRate(75.0), RhythmType.SINUS, 42L, Instant.EPOCH);

        assertThat(max(response.leads().get("II"))).isGreaterThan(0.9);
        assertThat(min(response.leads().get("aVR"))).isLessThan(-0.55);
        assertThat(max(response.leads().get("aVR"))).isLessThan(0.2);

        // Classic R-wave progression across precordial leads: V1 predominantly negative S, V4/V5 tall upright R
        double v1Max = max(response.leads().get("V1"));
        double v1Min = min(response.leads().get("V1"));
        double v4Max = max(response.leads().get("V4"));
        double v5Max = max(response.leads().get("V5"));
        assertThat(Math.abs(v1Min)).isGreaterThan(v1Max);
        assertThat(v4Max).isGreaterThan(1.3);
        assertThat(v5Max).isGreaterThan(1.2);
        assertThat(v4Max).isGreaterThan(v1Max);
    }

    @Test
    void asystoleAndZeroHeartRateFlatlineAcrossAll12Leads() {
        var asystole = generator.generate(VitalsSnapshot.defaults().withHeartRate(0.0), RhythmType.ASYSTOLE, 42L, Instant.EPOCH);
        var zeroSinus = generator.generate(VitalsSnapshot.defaults().withHeartRate(0.0), RhythmType.SINUS, 42L, Instant.EPOCH);

        assertThat(asystole.heartRate()).isZero();
        assertThat(zeroSinus.heartRate()).isZero();

        for (String lead : asystole.leads().keySet()) {
            assertThat(asystole.leads().get(lead)).containsOnly(0.0);
            assertThat(zeroSinus.leads().get(lead)).containsOnly(0.0);
        }
    }

    private static double max(double[] values) {
        double m = Double.NEGATIVE_INFINITY;
        for (double v : values) m = Math.max(m, v);
        return m;
    }

    private static double min(double[] values) {
        double m = Double.POSITIVE_INFINITY;
        for (double v : values) m = Math.min(m, v);
        return m;
    }
}
