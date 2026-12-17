package be.pxl.healthcareapi.vitals.services;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.repository.VitalsRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class VitalsRampServiceTest {

    @Mock
    private SimpMessagingTemplate messaging;

    @Test
    void shockFlatlineStopsRampingAndRecoversOnlyPreShockHeartRate() {
        VitalsRepository repo = new VitalsRepository();
        VitalsRampService ramp = new VitalsRampService(repo, messaging);
        VitalsSnapshot preShock = new VitalsSnapshot(142, 89, 20, 41, 1.2, 105, 65, 38.0);
        repo.update(ignored -> preShock);
        ramp.setTarget(preShock);

        var shock = ramp.startShockFlatline();
        assertThat(shock.previousHeartRate()).isEqualTo(142);
        assertThat(shock.flatline().heartRate()).isZero();
        assertThat(ramp.target().heartRate()).isZero();

        ramp.tick();
        assertThat(repo.current().heartRate()).isZero();
        verifyNoInteractions(messaging);

        // Andere parameter wijzigen tijdens flatline verbreekt het hartslagherstel niet
        ramp.setTarget(new VitalsSnapshot(0, 94, 20, 41, 1.2, 105, 65, 38.0));
        ramp.tick();
        assertThat(repo.current().heartRate()).isZero();
        assertThat(repo.current().spo2()).isEqualTo(89.2);
        verify(messaging).convertAndSend(eq("/topic/vitals"), any(Object.class));

        VitalsSnapshot restored = ramp.finishShockRecovery(shock.heartRateGeneration(), shock.previousHeartRate());
        assertThat(restored).isNotNull();
        // Direct na flatline springt zowel de actuele hartslag als het ramp-doel terug naar 142
        assertThat(restored.heartRate()).isEqualTo(142);
        assertThat(restored.spo2()).isEqualTo(89.2);
        assertThat(repo.current().heartRate()).isEqualTo(142);
        assertThat(ramp.target().heartRate()).isEqualTo(142);
        assertThat(ramp.target().spo2()).isEqualTo(94);

        ramp.tick();
        assertThat(repo.current().heartRate()).isEqualTo(142);
        assertThat(repo.current().spo2()).isEqualTo(89.4);
    }

    @Test
    void consecutiveShocksDuringFlatlinePreserveOriginalPreShockHeartRate() {
        VitalsRepository repo = new VitalsRepository();
        VitalsRampService ramp = new VitalsRampService(repo, messaging);
        VitalsSnapshot preShock = new VitalsSnapshot(140, 98, 15, 38, 1.0, 120, 80, 36.5);
        repo.update(ignored -> preShock);
        ramp.setTarget(preShock);

        var firstShock = ramp.startShockFlatline();
        var secondShock = ramp.startShockFlatline();
        assertThat(secondShock.previousHeartRate()).isEqualTo(140);

        assertThat(ramp.finishShockRecovery(firstShock.heartRateGeneration(), firstShock.previousHeartRate())).isNull();
        assertThat(repo.current().heartRate()).isZero();

        VitalsSnapshot restored = ramp.finishShockRecovery(secondShock.heartRateGeneration(), secondShock.previousHeartRate());
        assertThat(restored).isNotNull();
        assertThat(restored.heartRate()).isEqualTo(140);
        assertThat(repo.current().heartRate()).isEqualTo(140);
    }

    @Test
    void manualHeartRateUpdateDuringFlatlineInvalidatesPendingShockRecovery() {
        VitalsRepository repo = new VitalsRepository();
        VitalsRampService ramp = new VitalsRampService(repo, messaging);
        VitalsSnapshot preShock = new VitalsSnapshot(130, 98, 15, 38, 1.0, 120, 80, 36.5);
        repo.update(ignored -> preShock);
        ramp.setTarget(preShock);

        var shock = ramp.startShockFlatline();
        ramp.setTarget(new VitalsSnapshot(90, 98, 15, 38, 1.0, 120, 80, 36.5));

        assertThat(ramp.finishShockRecovery(shock.heartRateGeneration(), shock.previousHeartRate())).isNull();
        assertThat(ramp.target().heartRate()).isEqualTo(90);
    }
}
