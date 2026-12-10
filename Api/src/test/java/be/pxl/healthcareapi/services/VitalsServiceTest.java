package be.pxl.healthcareapi.services;

import be.pxl.healthcareapi.domein.VitalsSnapshot;
import be.pxl.healthcareapi.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.dto.VitalsUpdateRequest;
import be.pxl.healthcareapi.repositories.VitalsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class VitalsServiceTest {

    @Mock
    VitalsRepository repository;

    @Mock
    VitalsRampService ramp;

    @Mock
    RhythmService rhythm;

    private final VitalsSnapshot current = new VitalsSnapshot(75, 98, 15, 38, 1.0, 120, 80, 36.5);

    /** The snapshot the ramp's update function is applied to. Tests can change it with applyUpdatesTo. */
    private VitalsSnapshot base = current;

    @BeforeEach
    void setUp() {
        // Sinus is the only rhythm for now, so its heart rate range drives validation.
        lenient().when(rhythm.current()).thenReturn(RhythmType.SINUS);

        // Apply the update function to the base, the same way the real ramp does.
        lenient().when(ramp.updateTarget(any())).thenAnswer(inv -> {
            UnaryOperator<VitalsSnapshot> change = inv.getArgument(0);
            return change.apply(base);
        });
    }

    private VitalsService service() {
        return new VitalsService(repository, ramp, rhythm);
    }

    private void applyUpdatesTo(VitalsSnapshot snapshot) {
        base = snapshot;
    }

    @Test
    void getReturnsCurrentSnapshot() {
        when(repository.current()).thenReturn(current);
        assertThat(service().get()).isEqualTo(current);
    }

    @Test
    void partialUpdateKeepsUnchangedFields() {
        applyUpdatesTo(current);

        VitalsSnapshot result = service().update(new VitalsUpdateRequest(120.0, null, null, null, null, null, null, null));

        assertThat(result).isEqualTo(new VitalsSnapshot(120, 98, 15, 38, 1.0, 120, 80, 36.5));
    }

    @Test
    void updateAllFieldsWhenProvided() {
        applyUpdatesTo(current);

        VitalsSnapshot result = service().update(new VitalsUpdateRequest(95.0, 98.0, 14.0, 40.0, 1.5, 120.0, 80.0, null));

        assertThat(result).isEqualTo(new VitalsSnapshot(95, 98, 14, 40, 1.5, 120, 80, 36.5));
    }

    @Test
    void rejectsHeartRateOutOfRange() {
        applyUpdatesTo(current);

        assertThatThrownBy(() -> service().update(new VitalsUpdateRequest(999.0, 98.0, 15.0, 38.0, 1.0, 120.0, 80.0, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsSpo2OutOfRange() {
        applyUpdatesTo(current);

        assertThatThrownBy(() -> service().update(new VitalsUpdateRequest(90.0, 120.0, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsEtco2OutOfRange() {
        applyUpdatesTo(current);

        assertThatThrownBy(() -> service().update(new VitalsUpdateRequest(90.0, 98.0, null, 120.0, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsRespRateOutOfRange() {
        applyUpdatesTo(current);

        assertThatThrownBy(() -> service().update(new VitalsUpdateRequest(90.0, null, 100.0, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void heartRateZeroIsAcceptedForFlatline() {
        applyUpdatesTo(current);

        VitalsSnapshot result = service().update(new VitalsUpdateRequest(0.0, 98.0, null, null, null, null, null, null));

        assertThat(result.heartRate()).isEqualTo(0);
    }

    @Test
    void respRateZeroIsAcceptedForFlatline() {
        applyUpdatesTo(current);

        VitalsSnapshot result = service().update(new VitalsUpdateRequest(90.0, 98.0, 0.0, null, null, null, null, null));

        assertThat(result.respRate()).isEqualTo(0);
    }

    @Test
    void rejectsSysBloodPressureOutOfRange() {
        applyUpdatesTo(current);

        assertThatThrownBy(() -> service().update(new VitalsUpdateRequest(null, null, null, null, null, 500.0, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsDiasBloodPressureOutOfRange() {
        applyUpdatesTo(current);

        assertThatThrownBy(() -> service().update(new VitalsUpdateRequest(null, null, null, null, null, null, 500.0, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void successfulUpdateWritesRampTarget() {
        applyUpdatesTo(current);

        VitalsSnapshot result = service().update(new VitalsUpdateRequest(90.0, null, null, null, null, null, null, null));

        assertThat(result).isEqualTo(new VitalsSnapshot(90, 98, 15, 38, 1.0, 120, 80, 36.5));
        verify(ramp).updateTarget(any());
    }

    @Test
    void temperatureUpdateIsValidatedAndKeepsOtherValues() {
        applyUpdatesTo(current);

        VitalsSnapshot result = service().update(new VitalsUpdateRequest(null, null, null, null, null, null, null, 38.2));

        assertThat(result).isEqualTo(new VitalsSnapshot(75, 98, 15, 38, 1.0, 120, 80, 38.2));
    }

    @Test
    void invalidTemperatureIsRejected() {
        applyUpdatesTo(current);

        for (double value : new double[]{19.9, 45.1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThatThrownBy(() -> service().update(
                    new VitalsUpdateRequest(null, null, null, null, null, null, null, value)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("temperature");
        }
    }

    @Test
    void temperatureRangeIncludesBothBoundaries() {
        applyUpdatesTo(current);

        for (double value : new double[]{20, 45}) {
            assertThat(service().update(new VitalsUpdateRequest(null, null, null, null, null, null, null, value))
                    .temperature()).isEqualTo(value);
        }
    }

    @Test
    void initialSnapshotAllowsInvasiveBloodPressureButUpdatesDoNot() {
        var request = new VitalsUpdateRequest(75.0, 98.0, 15.0, 38.0, 1.0, 250.0, 80.0, null);

        assertThat(VitalsService.initialSnapshot(request))
                .isEqualTo(new VitalsSnapshot(75, 98, 15, 38, 1.0, 250, 80, 36.5));
        verifyNoInteractions(repository);

        var outOfRange = new VitalsUpdateRequest(75.0, 98.0, 15.0, 38.0, 1.0, 301.0, 80.0, null);
        applyUpdatesTo(current);
        assertThatThrownBy(() -> service().update(outOfRange))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sysIbp");
    }

    @Test
    void zeroHeartRateIsOnlyAllowedAsFlatline() {
        applyUpdatesTo(current);

        assertThatCode(() -> service().update(new VitalsUpdateRequest(0.0, null, null, null, null, null, null, null)))
                .doesNotThrowAnyException();
    }

    @Test
    void approachStopsAtTargetWithoutOvershoot() {
        assertThat(VitalsRampService.approach(75, 80, 2)).isEqualTo(77);
        assertThat(VitalsRampService.approach(77, 80, 2)).isEqualTo(79);
        assertThat(VitalsRampService.approach(79, 80, 2)).isEqualTo(80);
        assertThat(VitalsRampService.approach(80, 80, 2)).isEqualTo(80);
    }

    @Test
    void approachReachesZeroExactlyForFlatline() {
        assertThat(VitalsRampService.approach(3, 0, 2)).isEqualTo(1);
        assertThat(VitalsRampService.approach(1, 0, 2)).isEqualTo(0);
    }

    @Test
    void approachRoundsFloatingPointStepsCleanly() {
        double value = 15.0;
        for (int i = 0; i < 60; i++) {
            value = VitalsRampService.approach(value, 25.0, 0.1);
        }
        assertThat(value).isEqualTo(21.0);
    }
}