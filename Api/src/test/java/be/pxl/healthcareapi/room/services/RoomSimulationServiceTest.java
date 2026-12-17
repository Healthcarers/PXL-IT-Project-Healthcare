package be.pxl.healthcareapi.room.services;

import be.pxl.healthcareapi.room.domein.Room;
import be.pxl.healthcareapi.room.domein.RoomStatus;
import be.pxl.healthcareapi.scenario.domein.Scenario;
import be.pxl.healthcareapi.scenario.domein.ScenarioStatus;
import be.pxl.healthcareapi.defibrillator.dto.PacingStatusResponse;
import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.HeartRateRange;
import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.dto.RhythmInfo;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.vitals.dto.VitalsUpdateRequest;
import be.pxl.healthcareapi.room.repository.RoomParticipantRepository;
import be.pxl.healthcareapi.room.repository.RoomRepository;
import be.pxl.healthcareapi.scenario.repository.ScenarioRepository;
import be.pxl.healthcareapi.room.services.RoomSimulationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static be.pxl.healthcareapi.room.services.RoomSimulationService.Action.*;
import static be.pxl.healthcareapi.room.services.RoomSimulationService.Status.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoomSimulationServiceTest {
    @Mock RoomRepository rooms;
    @Mock RoomParticipantRepository participants;
    @Mock ScenarioRepository scenarios;
    @Mock SimpMessagingTemplate messaging;
    private final UUID owner = UUID.randomUUID();
    private final AtomicLong clock = new AtomicLong(1000);
    private final VitalsSnapshot initial = new VitalsSnapshot(132, 89, 26, 48, 1.4, 275, 160, 36.5);
    private RoomSimulationService service;
    private Room room;
    private Scenario selected;

    @BeforeEach
    void setUp() {
        service = new RoomSimulationService(rooms, participants, scenarios, messaging, clock::get);
        selected = scenario(ScenarioStatus.PUBLISHED, initial);
        room = room("ABC123", selected);
        when(rooms.findByCode("ABC123")).thenReturn(Optional.of(room));
    }

    @Test
    void preselectedValuesAndLoadingAnotherScenarioStayIsolatedToTheRoom() {
        Room second = room("DEF456", null);
        when(rooms.findByCode("DEF456")).thenReturn(Optional.of(second));
        assertThat(service.getVitals("abc123", owner)).isNull();
        assertThat(service.getVitals("DEF456", owner)).isNull();

        service.control("ABC123", owner, START);
        assertThat(service.getVitals("abc123", owner)).isEqualTo(VitalsResponse.from(initial));

        var nextVitals = new VitalsSnapshot(40, 75, 8, 24, 0.6, 90, 50, 36.5);
        var next = scenario(ScenarioStatus.PUBLISHED, nextVitals);
        when(scenarios.findById(next.getId())).thenReturn(Optional.of(next));
        clearInvocations(messaging);
        var loaded = service.load("ABC123", owner, next.getId());
        assertThat(loaded.status()).isEqualTo(READY);
        assertThat(loaded.scenario().id()).isEqualTo(next.getId());
        assertThat(loaded.vitals()).isEqualTo(VitalsResponse.from(nextVitals));
        assertThat(service.getVitals("ABC123", owner)).isEqualTo(VitalsResponse.from(initial));
        assertThat(service.snapshots()).containsEntry("ABC123", initial);
        verify(messaging, never()).convertAndSend(eq("/topic/rooms/ABC123/vitals"), any(Object.class));

        var started = service.control("ABC123", owner, START);
        assertThat(started.vitals()).isEqualTo(VitalsResponse.from(nextVitals));
        assertThat(service.snapshots()).containsEntry("ABC123", nextVitals)
                .containsEntry("DEF456", VitalsSnapshot.defaults());
        verify(messaging).convertAndSend("/topic/rooms/ABC123/vitals", VitalsResponse.from(nextVitals));
        verify(messaging).convertAndSend("/topic/rooms/ABC123/simulation-changed", Boolean.TRUE);
        verify(messaging, never()).convertAndSend(eq("/topic/vitals"), any(Object.class));
    }

    @Test
    void pauseFreezesElapsedTime() {
        service.control("ABC123", owner, START);
        clock.addAndGet(5300);

        var paused = service.control("ABC123", owner, PAUSE);
        clock.addAndGet(9000);

        assertThat(paused.elapsedMillis()).isEqualTo(5300);
        assertThat(service.get("ABC123", owner).elapsedMillis()).isEqualTo(5300);
        assertThat(service.snapshots()).containsEntry("ABC123", initial);
    }

    @Test
    void resumeContinuesElapsedTime() {
        service.control("ABC123", owner, START);
        clock.addAndGet(5300);
        service.control("ABC123", owner, PAUSE);
        clock.addAndGet(9000);

        service.control("ABC123", owner, START);
        clock.addAndGet(1700);

        assertThat(service.get("ABC123", owner).elapsedMillis()).isEqualTo(7000);
    }

    @Test
    void restartResetsElapsedTime() {
        service.control("ABC123", owner, START);
        clock.addAndGet(5300);

        var restarted = service.control("ABC123", owner, RESTART);

        assertThat(restarted.status()).isEqualTo(RUNNING);
        assertThat(restarted.elapsedMillis()).isZero();
        assertThat(restarted.vitals()).isEqualTo(VitalsResponse.from(initial));

        clock.addAndGet(4000);

        assertThat(service.get("ABC123", owner).elapsedMillis()).isEqualTo(4000);
    }

    @Test
    void rejectsNonHostsUnstartedRoomsDraftsAndInvalidTransitions() {
        assertThatThrownBy(() -> service.control("ABC123", UUID.randomUUID(), START))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.control("ABC123", owner, PAUSE))
                .isInstanceOf(IllegalStateException.class);
        var draft = scenario(ScenarioStatus.DRAFT, initial);
        when(scenarios.findById(draft.getId())).thenReturn(Optional.of(draft));
        assertThatThrownBy(() -> service.load("ABC123", owner, draft.getId()))
                .isInstanceOf(IllegalStateException.class);
        service.control("ABC123", owner, START);
        assertThatThrownBy(() -> service.control("ABC123", owner, START))
                .isInstanceOf(IllegalStateException.class);
        room.close();
        assertThatThrownBy(() -> service.control("ABC123", owner, RESTART))
                .isInstanceOf(IllegalStateException.class);
        ReflectionTestUtils.setField(room, "status", RoomStatus.OPEN);
        assertThatThrownBy(() -> service.get("ABC123", owner)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void emptyRoomRequiresAScenarioAndOnlyMembersCanReadVitals() {
        room.assignScenario(null);
        assertThatThrownBy(() -> service.control("ABC123", owner, START))
                .isInstanceOf(IllegalStateException.class);
        UUID learner = UUID.randomUUID();
        when(participants.existsByRoomIdAndUserId(room.getId(), learner)).thenReturn(true);
        assertThat(service.getVitals("ABC123", learner)).isNull();
        assertThatThrownBy(() -> service.getVitals("ABC123", UUID.randomUUID()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void closeRemovesRuntimeOnlyAfterCommitNotRollback() {
        service.get("ABC123", owner);
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.endAfterCommit("abc123");
            assertThat(service.snapshots()).containsKey("ABC123");
            var synchronization = TransactionSynchronizationManager.getSynchronizations().getFirst();
            synchronization.afterCompletion(1);
            assertThat(service.snapshots()).containsKey("ABC123");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.endAfterCommit("abc123");
            TransactionSynchronizationManager.getSynchronizations().getFirst().afterCommit();
            assertThat(service.snapshots()).doesNotContainKey("ABC123");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shockFlatlineAndRecoveryStayScopedToStartedRoomAndIgnoreStaleSequence() {
        UUID learner = UUID.randomUUID();
        UUID outsider = UUID.randomUUID();
        when(participants.existsByRoomIdAndUserId(room.getId(), outsider)).thenReturn(false);
        when(participants.existsByRoomIdAndUserId(room.getId(), learner)).thenReturn(true);

        assertThatThrownBy(() -> service.startShockFlatline("ABC123", outsider))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.startShockFlatline("ABC123", learner))
                .isInstanceOf(IllegalStateException.class);

        service.control("ABC123", owner, START);
        // Lector wijzigt live parameters vóór de schok (mag na schok NIET terugvallen naar scenario-basisparameters)
        service.updateVitals("ABC123", owner, new VitalsUpdateRequest(
                148.0, 84.0, null, null, null, null, null, 38.4));
        for (int i = 0; i < 100; i++) {
            service.rampTick();
        }
        VitalsSnapshot preShock = service.streamingSnapshots().get("ABC123");
        assertThat(preShock.heartRate()).isEqualTo(148.0);
        assertThat(preShock.spo2()).isEqualTo(84.0);
        assertThat(preShock.temperature()).isEqualTo(38.4);
        clearInvocations(messaging);

        var shock = service.startShockFlatline("abc123", learner);
        assertThat(shock.roomCode()).isEqualTo("ABC123");
        assertThat(shock.flatline().heartRate()).isZero();
        assertThat(shock.flatline().spo2()).isEqualTo(84.0);
        assertThat(shock.preShockHeartRate()).isEqualTo(148.0);
        assertThat(service.streamingSnapshots().get("ABC123").heartRate()).isZero();
        verify(messaging).convertAndSend("/topic/rooms/ABC123/vitals", VitalsResponse.from(shock.flatline()));
        verify(messaging).convertAndSend("/topic/rooms/ABC123/simulation-changed", Boolean.TRUE);
        verify(messaging, never()).convertAndSend(eq("/topic/vitals"), any(Object.class));

        // rampTick tijdens flatline houdt hartslag op 0
        service.rampTick();
        assertThat(service.streamingSnapshots().get("ABC123").heartRate()).isZero();

        // Stale sequence is genegeerd
        service.finishShockRecovery("ABC123", shock.shockSequence() - 1, shock.preShockHeartRate());
        assertThat(service.streamingSnapshots().get("ABC123").heartRate()).isZero();

        // Lector past SpO2 aan tijdens de 2s flatline: recovery blijft behouden en herstelt HF meteen zonder omhoog te rampen
        service.updateVitals("ABC123", owner, new VitalsUpdateRequest(
                null, 82.0, null, null, null, null, null, null));
        service.finishShockRecovery("ABC123", shock.shockSequence(), shock.preShockHeartRate());
        // Direct na 2s flatline staat hartfrequentie meteen weer op 148 en blijft SpO2 apart rampen naar 82
        assertThat(service.streamingSnapshots().get("ABC123").heartRate()).isEqualTo(148.0);
        assertThat(service.get("ABC123", owner).vitals().heartRate()).isEqualTo(148.0);
        service.rampTick();
        assertThat(service.streamingSnapshots().get("ABC123").heartRate()).isEqualTo(148.0);
        assertThat(service.streamingSnapshots().get("ABC123").spo2()).isEqualTo(83.8);
        for (int i = 0; i < 10; i++) {
            service.rampTick();
        }
        assertThat(service.streamingSnapshots().get("ABC123").heartRate()).isEqualTo(148.0);
        assertThat(service.streamingSnapshots().get("ABC123").spo2()).isEqualTo(82.0);
        assertThat(service.streamingSnapshots().get("ABC123").temperature()).isEqualTo(38.4);

        // Consecutieve tweede schok tijdens flatline behoudt de oorspronkelijke pre-schok HF en herstelt direct
        var firstRapidShock = service.startShockFlatline("ABC123", learner);
        var secondRapidShock = service.startShockFlatline("ABC123", learner);
        assertThat(secondRapidShock.preShockHeartRate()).isEqualTo(148.0);
        service.finishShockRecovery("ABC123", firstRapidShock.shockSequence(), firstRapidShock.preShockHeartRate());
        assertThat(service.streamingSnapshots().get("ABC123").heartRate()).isZero();
        assertThat(service.get("ABC123", owner).vitals().heartRate()).isZero();
        service.finishShockRecovery("ABC123", secondRapidShock.shockSequence(), secondRapidShock.preShockHeartRate());
        assertThat(service.streamingSnapshots().get("ABC123").heartRate()).isEqualTo(148.0);
        assertThat(service.get("ABC123", owner).vitals().heartRate()).isEqualTo(148.0);

        // Restart verhoogt shockSequence zodat een eerdere timer geen effect meer heeft
        var secondShock = service.startShockFlatline("ABC123", learner);
        service.control("ABC123", owner, RESTART);
        service.finishShockRecovery("ABC123", secondShock.shockSequence(), secondShock.preShockHeartRate());
        assertThat(service.streamingSnapshots()).containsEntry("ABC123", initial);

        // Lector-update van hartfrequentie tijdens 2s flatline verhoogt shockSequence zodat herstel die wijziging niet overschrijft
        var thirdShock = service.startShockFlatline("ABC123", learner);
        service.updateVitals("ABC123", owner, new VitalsUpdateRequest(
                105.0, null, null, null, null, null, null, null));
        service.finishShockRecovery("ABC123", thirdShock.shockSequence(), thirdShock.preShockHeartRate());
        assertThat(service.get("ABC123", owner).vitals().heartRate()).isEqualTo(105.0);
    }

    @Test
    void rhythmIsScopedPerRoomSnapsHeartRateImmediatelyAndBroadcastsOnRoomTopic() {
        Room second = room("DEF456", scenario(ScenarioStatus.PUBLISHED, initial));
        when(rooms.findByCode("DEF456")).thenReturn(Optional.of(second));
        UUID learner = UUID.randomUUID();
        when(participants.existsByRoomIdAndUserId(room.getId(), learner)).thenReturn(true);

        assertThat(service.getRhythm("ABC123", learner)).isNull();
        service.control("ABC123", owner, START);
        assertThat(service.getRhythm("ABC123", learner)).isEqualTo(RhythmInfo.from(RhythmType.SINUS));
        assertThat(service.getRhythm("DEF456", owner)).isNull();

        clearInvocations(messaging);
        var updated = service.updateRhythm("ABC123", owner, RhythmType.SINUS);
        double defaultBpm = RhythmType.SINUS.heartRate().defaultBpm();
        var expectedVitals = VitalsResponse.from(initial.withHeartRate(defaultBpm));

        assertThat(updated.rhythm()).isEqualTo(RhythmInfo.from(RhythmType.SINUS));
        assertThat(updated.vitals().heartRate()).isEqualTo(defaultBpm);
        assertThat(service.getVitals("ABC123", learner).heartRate()).isEqualTo(defaultBpm);
        assertThat(service.streamingStates().get("ABC123").vitals().heartRate()).isEqualTo(defaultBpm);
        assertThat(service.streamingStates().get("ABC123").rhythm()).isEqualTo(RhythmType.SINUS);
        verify(messaging).convertAndSend("/topic/rooms/ABC123/vitals", expectedVitals);
        verify(messaging).convertAndSend("/topic/rooms/ABC123/rhythm", RhythmInfo.from(RhythmType.SINUS));
        verify(messaging).convertAndSend("/topic/rooms/ABC123/simulation-changed", Boolean.TRUE);
        verify(messaging, never()).convertAndSend(eq("/topic/rhythm"), any(Object.class));
        verify(messaging, never()).convertAndSend(eq("/topic/rooms/DEF456/rhythm"), any(Object.class));
        verify(messaging, never()).convertAndSend(eq("/topic/rooms/DEF456/vitals"), any(Object.class));
    }

    @Test
    void rhythmEndpointsRejectNonMembersNonHostsAndNullType() {
        UUID outsider = UUID.randomUUID();
        when(participants.existsByRoomIdAndUserId(room.getId(), outsider)).thenReturn(false);

        assertThatThrownBy(() -> service.getRhythm("ABC123", outsider))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.updateRhythm("ABC123", outsider, RhythmType.SINUS))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.updateRhythm("ABC123", owner, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void heartRateValidationAllowsZeroDownThroughSinusRangeAndEnforcesFutureRhythmMinimums() {
        service.control("ABC123", owner, START);

        assertThatCode(() -> service.updateVitals("ABC123", owner,
                new VitalsUpdateRequest(0.0, null, null, null, null, null, null, null)))
                .doesNotThrowAnyException();
        assertThatCode(() -> service.updateVitals("ABC123", owner,
                new VitalsUpdateRequest(30.0, null, null, null, null, null, null, null)))
                .doesNotThrowAnyException();
        assertThatCode(() -> service.updateVitals("ABC123", owner,
                new VitalsUpdateRequest(220.0, null, null, null, null, null, null, null)))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> service.updateVitals("ABC123", owner,
                new VitalsUpdateRequest(-1.0, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.updateVitals("ABC123", owner,
                new VitalsUpdateRequest(221.0, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);

        HeartRateRange restrictedRange = new HeartRateRange(40, 75, 200);
        assertThatCode(() -> RoomSimulationService.validateHeartRate(0.0, restrictedRange))
                .doesNotThrowAnyException();
        assertThatCode(() -> RoomSimulationService.validateHeartRate(40.0, restrictedRange))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> RoomSimulationService.validateHeartRate(30.0, restrictedRange))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RoomSimulationService.validateHeartRate(201.0, restrictedRange))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void loadRestartAndShockRecoveryResetRhythmToSinus() {
        UUID learner = UUID.randomUUID();
        when(participants.existsByRoomIdAndUserId(room.getId(), learner)).thenReturn(true);

        service.control("ABC123", owner, START);
        var next = scenario(ScenarioStatus.PUBLISHED, VitalsSnapshot.defaults());
        when(scenarios.findById(next.getId())).thenReturn(Optional.of(next));

        var loaded = service.load("ABC123", owner, next.getId());
        assertThat(loaded.rhythm()).isEqualTo(RhythmInfo.from(RhythmType.SINUS));

        var restarted = service.control("ABC123", owner, RESTART);
        assertThat(restarted.rhythm()).isEqualTo(RhythmInfo.from(RhythmType.SINUS));

        var shock = service.startShockFlatline("ABC123", learner);
        clearInvocations(messaging);
        service.finishShockRecovery("ABC123", shock.shockSequence(), shock.preShockHeartRate());

        assertThat(service.streamingStates().get("ABC123").rhythm()).isEqualTo(RhythmType.SINUS);
        verify(messaging).convertAndSend("/topic/rooms/ABC123/rhythm", RhythmInfo.from(RhythmType.SINUS));
    }

    @Test
    void activePacingCapturesLowHeartRateRestoresOnDisableAndResetsOnShockAndRestart() {
        VitalsSnapshot bradycardia = new VitalsSnapshot(35, 94, 14, 36, 1.0, 95, 58, 36.4);
        Room pacedRoom = room("PACE01", scenario(ScenarioStatus.PUBLISHED, bradycardia));
        when(rooms.findByCode("PACE01")).thenReturn(Optional.of(pacedRoom));
        UUID learner = UUID.randomUUID();
        when(participants.existsByRoomIdAndUserId(pacedRoom.getId(), learner)).thenReturn(true);

        // READY-simulatie weigert pacing en geeft null terug bij getPacing
        assertThat(service.getPacing("PACE01", learner)).isNull();
        assertThatThrownBy(() -> service.updatePacing("PACE01", learner, new PacingState(true, 70, 60)))
                .isInstanceOf(IllegalStateException.class);

        service.control("PACE01", owner, START);
        service.control("ABC123", owner, START);

        // Onder capture-drempel (30 mA): nog geen capture, effectieve HR blijft 35
        var noCapture = service.updatePacing("PACE01", learner, new PacingState(true, 70, 30));
        assertThat(noCapture).isEqualTo(new PacingStatusResponse(true, 70, 30, false, 35.0));
        assertThat(service.getVitals("PACE01", learner).heartRate()).isEqualTo(35.0);
        assertThat(service.streamingStates().get("PACE01").pacedCapture()).isFalse();

        // Vanaf capture-drempel (60 mA): capture op 70 bpm, geïsoleerd van andere room
        clearInvocations(messaging);
        var captured = service.updatePacing("PACE01", learner, new PacingState(true, 70, 60));
        assertThat(captured).isEqualTo(new PacingStatusResponse(true, 70, 60, true, 70.0));
        assertThat(service.getVitals("PACE01", learner).heartRate()).isEqualTo(70.0);
        assertThat(service.streamingStates().get("PACE01").pacedCapture()).isTrue();
        assertThat(service.streamingStates().get("PACE01").vitals().heartRate()).isEqualTo(70.0);
        verify(messaging).convertAndSend("/topic/rooms/PACE01/vitals", VitalsResponse.from(bradycardia.withHeartRate(70.0)));
        verify(messaging).convertAndSend("/topic/rooms/PACE01/pacing", captured);
        verify(messaging, never()).convertAndSend(eq("/topic/rooms/ABC123/pacing"), any(Object.class));

        // Pacing uitzetten herstelt direct de onderliggende hartslag (35 bpm)
        var disabled = service.updatePacing("PACE01", learner, new PacingState(false, 70, 60));
        assertThat(disabled).isEqualTo(new PacingStatusResponse(false, 70, 60, false, 35.0));
        assertThat(service.getVitals("PACE01", learner).heartRate()).isEqualTo(35.0);

        // Schok tijdens actieve pacing schakelt pacing uit en bewaart echte onderliggende HR (35, niet 70)
        service.updatePacing("PACE01", learner, new PacingState(true, 70, 60));
        var shock = service.startShockFlatline("PACE01", learner);
        assertThat(shock.preShockHeartRate()).isEqualTo(35.0);
        assertThat(service.getPacing("PACE01", learner).active()).isFalse();

        // Restart zet actieve pacing ook automatisch uit
        service.finishShockRecovery("PACE01", shock.shockSequence(), shock.preShockHeartRate());
        service.updatePacing("PACE01", learner, new PacingState(true, 80, 70));
        service.control("PACE01", owner, RESTART);
        assertThat(service.getPacing("PACE01", learner)).isEqualTo(new PacingStatusResponse(false, 70, 0, false, 35.0));
    }

    private Room room(String code, Scenario scenario) {
        var result = new Room(code, "Simulatie", owner);
        ReflectionTestUtils.setField(result, "id", UUID.randomUUID());
        result.assignScenario(scenario);
        result.start();
        return result;
    }

    private Scenario scenario(ScenarioStatus status, VitalsSnapshot values) {
        var result = new Scenario("Oefening", "Beschrijving", values, List.of("Evaluatie"), status);
        ReflectionTestUtils.setField(result, "id", UUID.randomUUID());
        return result;
    }
}
