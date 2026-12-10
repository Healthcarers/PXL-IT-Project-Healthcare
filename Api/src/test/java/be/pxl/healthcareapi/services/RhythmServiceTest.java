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
import org.springframework.messaging.simp.SimpMessagingTemplate;

import static org.assertj.core.api.AssertionsForClassTypes.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RhythmServiceTest {

    @Mock
    VitalsRepository repo;
    @Mock
    SimpMessagingTemplate messaging;

    private VitalsRampService ramp;
    private RhythmService rhythm;
    private VitalsService vitals;

    @BeforeEach
    void setUp() {
        when(repo.current()).thenReturn(VitalsSnapshot.defaults());
        ramp = new VitalsRampService(repo, messaging);
        rhythm = new RhythmService(ramp, messaging);
        vitals = new VitalsService(repo, ramp, rhythm);
    }

    @Test
    void setSinusMovesHeartRateTargetToDefault() {
        rhythm.set(RhythmType.SINUS);

        assertThat(ramp.target().heartRate()).isEqualTo(75);
    }

    @Test
    void rejectsHeartRateBelowRhythmRange() {
        assertThatThrownBy(() -> vitals.update(hr(30)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void allowsZeroForFlatline() {
        assertThatCode(() -> vitals.update(hr(0))).doesNotThrowAnyException();
    }

    private static VitalsUpdateRequest hr(double bpm) {
        return new VitalsUpdateRequest(bpm, null, null, null, null, null, null, null);
    }
}