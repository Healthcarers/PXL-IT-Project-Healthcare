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

        VitalsSnapshot restoredTarget = ramp.finishShockRecovery(shock.heartRateGeneration(), shock.previousHeartRate());
        assertThat(restoredTarget).isNotNull();
        // Direct na flatline blijft de actuele hartslag nog 0 en start de ramp opnieuw vanaf 0
        assertThat(repo.current().heartRate()).isZero();
        assertThat(repo.current().spo2()).isEqualTo(89.2);
        assertThat(restoredTarget.heartRate()).isEqualTo(142);
        assertThat(ramp.target().heartRate()).isEqualTo(142);
        assertThat(ramp.target().spo2()).isEqualTo(94);

        ramp.tick();
        assertThat(repo.current().heartRate()).isEqualTo(0.5);
        for (int i = 0; i < 19; i++) {
            ramp.tick();
        }
        assertThat(repo.current().heartRate()).isEqualTo(10.0);

        // Tweede schok midden in het herstel-rampen (op 10 bpm) bewaart 142 bpm als hersteldoel
        var midRampShock = ramp.startShockFlatline();
        assertThat(midRampShock.previousHeartRate()).isEqualTo(142);
        ramp.finishShockRecovery(midRampShock.heartRateGeneration(), midRampShock.previousHeartRate());
        for (int i = 0; i < 300; i++) {
            ramp.tick();
        }
        assertThat(repo.current().heartRate()).isEqualTo(142);
        assertThat(repo.current().spo2()).isEqualTo(94);
    }

    @Test
    void manualHeartRateUpdateDuringRecoveryRampClearsSavedRecoveryTarget() {
        VitalsRepository repo = new VitalsRepository();
        VitalsRampService ramp = new VitalsRampService(repo, messaging);
        VitalsSnapshot preShock = new VitalsSnapshot(140, 98, 15, 38, 1.0, 120, 80, 36.5);
        repo.update(ignored -> preShock);
        ramp.setTarget(preShock);

        var shock = ramp.startShockFlatline();
        ramp.finishShockRecovery(shock.heartRateGeneration(), shock.previousHeartRate());
        for (int i = 0; i < 20; i++) {
            ramp.tick();
        }
        assertThat(repo.current().heartRate()).isEqualTo(10.0);

        // Handmatige HF-update door gebruiker heft bewaard hersteldoel (140) op
        ramp.setTarget(new VitalsSnapshot(80, 98, 15, 38, 1.0, 120, 80, 36.5));
        for (int i = 0; i < 20; i++) {
            ramp.tick();
        }
        assertThat(repo.current().heartRate()).isEqualTo(20.0);

        var nextShock = ramp.startShockFlatline();
        assertThat(nextShock.previousHeartRate()).isEqualTo(20.0);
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
