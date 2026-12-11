package be.pxl.healthcareapi.defibrillator.services;

import be.pxl.healthcareapi.defibrillator.services.DefibrillatorService;
import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.defibrillator.dto.DefibrillatorShockRequest;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.exception.NotFoundException;
import be.pxl.healthcareapi.vitals.repository.VitalsRepository;
import be.pxl.healthcareapi.room.services.RoomSimulationOperations;
import be.pxl.healthcareapi.room.services.RoomSimulationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DefibrillatorServiceTest {

    private final UUID userId = UUID.randomUUID();

    @Mock
    private VitalsRepository vitalsRepository;

    @Mock
    private RoomSimulationOperations roomSimulationService;

    @Mock
    private SimpMessagingTemplate messaging;

    @Mock
    private ScheduledExecutorService scheduler;

    private DefibrillatorService createService() {
        return new DefibrillatorService(
                vitalsRepository,
                roomSimulationService,
                messaging,
                scheduler,
                DefibrillatorService.DEFAULT_RECOVERY_DELAY
        );
    }

    private AtomicReference<VitalsSnapshot> stubRepositoryState(VitalsSnapshot initial) {
        AtomicReference<VitalsSnapshot> state = new AtomicReference<>(initial);
        when(vitalsRepository.update(any())).thenAnswer(invocation -> {
            UnaryOperator<VitalsSnapshot> change = invocation.getArgument(0);
            return state.updateAndGet(change);
        });
        return state;
    }

    private ScheduledFuture<?> stubScheduledTask() {
        ScheduledFuture<?> future = mock(ScheduledFuture.class);
        doReturn(future).when(scheduler).schedule(any(Runnable.class), eq(2000L), eq(TimeUnit.MILLISECONDS));
        return future;
    }

    @Test
    void deliverRoomShockFlatlinesAndRestoresHealthyScenarioBaselineAndCleansMapAfterTwoSeconds() {
        VitalsSnapshot flatline = new VitalsSnapshot(0, 91, 22, 30, 0.8, 95, 60, 36.7);
        VitalsSnapshot healthyScenarioBaseline = new VitalsSnapshot(72, 99, 14, 39, 1.2, 118, 76, 36.8);

        when(roomSimulationService.startShockFlatline("abc123", userId)).thenReturn(
                new RoomSimulationService.ShockFlatlineResult("ABC123", 1L, flatline, healthyScenarioBaseline)
        );
        stubScheduledTask();

        DefibrillatorService service = createService();
        VitalsSnapshot immediate = service.deliverShock(new DefibrillatorShockRequest(150, " abc123 "), userId);

        assertThat(immediate).isEqualTo(flatline);
        assertThat(service.pendingRecoveryCount()).isEqualTo(1);
        verify(roomSimulationService).startShockFlatline("abc123", userId);
        verifyNoInteractions(vitalsRepository, messaging);

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(taskCaptor.capture(), eq(2000L), eq(TimeUnit.MILLISECONDS));

        taskCaptor.getValue().run();
        verify(roomSimulationService).finishShockRecovery("ABC123", 1L, healthyScenarioBaseline);
        assertThat(service.pendingRecoveryCount()).isZero();
    }

    @Test
    void deliverRoomShockUsesDefaultsSafetyNetWhenScenarioBaselineIsCritical() {
        VitalsSnapshot flatline = new VitalsSnapshot(0, 84, 24, 28, 0.4, 70, 45, 36.5);
        VitalsSnapshot criticalScenarioBaseline = new VitalsSnapshot(195, 84, 24, 28, 0.4, 70, 45, 36.5);

        when(roomSimulationService.startShockFlatline("ABC123", userId)).thenReturn(
                new RoomSimulationService.ShockFlatlineResult("ABC123", 2L, flatline, criticalScenarioBaseline)
        );
        stubScheduledTask();

        createService().deliverShock(new DefibrillatorShockRequest(200, "ABC123"), userId);

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(taskCaptor.capture(), eq(2000L), eq(TimeUnit.MILLISECONDS));

        taskCaptor.getValue().run();
        verify(roomSimulationService).finishShockRecovery("ABC123", 2L, VitalsSnapshot.defaults());
    }

    @Test
    void concurrentRoomsKeepSeparatePendingRecoveriesWhileSameRoomReplacesPreviousTimer() {
        ScheduledFuture<?> roomAFuture1 = mock(ScheduledFuture.class);
        ScheduledFuture<?> roomBFuture = mock(ScheduledFuture.class);
        ScheduledFuture<?> roomAFuture2 = mock(ScheduledFuture.class);
        doReturn(roomAFuture1)
                .doReturn(roomBFuture)
                .doReturn(roomAFuture2)
                .when(scheduler)
                .schedule(any(Runnable.class), eq(2000L), eq(TimeUnit.MILLISECONDS));

        VitalsSnapshot flatline = new VitalsSnapshot(0, 95, 16, 38, 1.0, 120, 80, 36.5);
        when(roomSimulationService.startShockFlatline("RM1", userId)).thenReturn(
                new RoomSimulationService.ShockFlatlineResult("RM1", 1L, flatline, VitalsSnapshot.defaults()),
                new RoomSimulationService.ShockFlatlineResult("RM1", 2L, flatline, VitalsSnapshot.defaults())
        );
        when(roomSimulationService.startShockFlatline("RM2", userId)).thenReturn(
                new RoomSimulationService.ShockFlatlineResult("RM2", 1L, flatline, VitalsSnapshot.defaults())
        );

        DefibrillatorService service = createService();
        service.deliverShock(new DefibrillatorShockRequest(150, "RM1"), userId);
        service.deliverShock(new DefibrillatorShockRequest(150, "RM2"), userId);
        verify(roomAFuture1, never()).cancel(false);
        assertThat(service.pendingRecoveryCount()).isEqualTo(2);

        service.deliverShock(new DefibrillatorShockRequest(200, "RM1"), userId);
        verify(roomAFuture1).cancel(false);
        verify(roomBFuture, never()).cancel(false);
        assertThat(service.pendingRecoveryCount()).isEqualTo(2);
    }

    @Test
    void olderOutOfOrderShockDoesNotCancelNewerTimerWhenSchedulingRecovery() {
        ScheduledFuture<?> newerFuture = mock(ScheduledFuture.class);
        doReturn(newerFuture)
                .when(scheduler)
                .schedule(any(Runnable.class), eq(2000L), eq(TimeUnit.MILLISECONDS));

        VitalsSnapshot flatline = new VitalsSnapshot(0, 95, 16, 38, 1.0, 120, 80, 36.5);
        DefibrillatorService service = createService();
        AtomicInteger callCount = new AtomicInteger(0);

        when(roomSimulationService.startShockFlatline("RACE01", userId)).thenAnswer(invocation -> {
            if (callCount.getAndIncrement() == 0) {
                // Simuleer een nieuwere schok die seq=2 al ingepland krijgt voordat seq=1 bij scheduleRecovery komt
                service.deliverShock(new DefibrillatorShockRequest(200, "RACE01"), userId);
                return new RoomSimulationService.ShockFlatlineResult("RACE01", 1L, flatline, VitalsSnapshot.defaults());
            }
            return new RoomSimulationService.ShockFlatlineResult("RACE01", 2L, flatline, VitalsSnapshot.defaults());
        });

        service.deliverShock(new DefibrillatorShockRequest(150, "RACE01"), userId);

        // Enkel seq=2 wordt ingepland; oudere seq=1 wordt overgeslagen en annuleert newerFuture niet
        verify(scheduler, times(1)).schedule(any(Runnable.class), eq(2000L), eq(TimeUnit.MILLISECONDS));
        verify(newerFuture, never()).cancel(false);
        assertThat(service.pendingRecoveryCount()).isEqualTo(1);
    }

    @Test
    void finallyCleansPendingRecoveryEntryEvenWhenRecoveryTaskThrows() {
        VitalsSnapshot flatline = new VitalsSnapshot(0, 95, 16, 38, 1.0, 120, 80, 36.5);
        when(roomSimulationService.startShockFlatline("ERR01", userId)).thenReturn(
                new RoomSimulationService.ShockFlatlineResult("ERR01", 1L, flatline, VitalsSnapshot.defaults())
        );
        doThrow(new RuntimeException("Simulated error"))
                .when(roomSimulationService).finishShockRecovery("ERR01", 1L, VitalsSnapshot.defaults());
        stubScheduledTask();

        DefibrillatorService service = createService();
        service.deliverShock(new DefibrillatorShockRequest(150, "ERR01"), userId);
        assertThat(service.pendingRecoveryCount()).isEqualTo(1);

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(taskCaptor.capture(), eq(2000L), eq(TimeUnit.MILLISECONDS));
        taskCaptor.getValue().run();

        assertThat(service.pendingRecoveryCount()).isZero();
    }

    @Test
    void deliverGlobalShockWhenNoRoomCodeSetsFlatlineAndRestoresDefaultsAfterTwoSeconds() {
        AtomicReference<VitalsSnapshot> state = stubRepositoryState(
                new VitalsSnapshot(180, 93, 18, 35, 1.0, 110, 70, 36.6)
        );
        stubScheduledTask();

        DefibrillatorService service = createService();
        VitalsSnapshot immediate = service.deliverShock(new DefibrillatorShockRequest(150, "  "), userId);

        assertThat(immediate.heartRate()).isZero();
        assertThat(immediate.spo2()).isEqualTo(93);
        verifyNoInteractions(roomSimulationService);
        verify(messaging).convertAndSend("/topic/vitals", VitalsResponse.from(immediate));

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(taskCaptor.capture(), eq(2000L), eq(TimeUnit.MILLISECONDS));

        taskCaptor.getValue().run();
        assertThat(state.get()).isEqualTo(VitalsSnapshot.defaults());
        verify(messaging).convertAndSend("/topic/vitals", VitalsResponse.from(VitalsSnapshot.defaults()));
        assertThat(service.pendingRecoveryCount()).isZero();
    }

    @Test
    void secondGlobalShockCancelsPendingRecoveryAndIgnoresStaleTimer() {
        AtomicReference<VitalsSnapshot> state = stubRepositoryState(
                new VitalsSnapshot(170, 95, 16, 35, 1.0, 110, 70, 36.5)
        );
        ScheduledFuture<?> firstFuture = mock(ScheduledFuture.class);
        ScheduledFuture<?> secondFuture = mock(ScheduledFuture.class);
        doReturn(firstFuture)
                .doReturn(secondFuture)
                .when(scheduler)
                .schedule(any(Runnable.class), eq(2000L), eq(TimeUnit.MILLISECONDS));

        DefibrillatorService service = createService();
        service.deliverShock(new DefibrillatorShockRequest(150, null), userId);
        service.deliverShock(new DefibrillatorShockRequest(200, null), userId);

        verify(firstFuture).cancel(false);

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler, times(2)).schedule(taskCaptor.capture(), eq(2000L), eq(TimeUnit.MILLISECONDS));

        taskCaptor.getAllValues().get(0).run();
        assertThat(state.get().heartRate()).isZero();
        assertThat(service.pendingRecoveryCount()).isEqualTo(1);

        taskCaptor.getAllValues().get(1).run();
        assertThat(state.get()).isEqualTo(VitalsSnapshot.defaults());
        assertThat(service.pendingRecoveryCount()).isZero();
    }

    @Test
    void deliverRoomShockPropagatesNotFoundWhenRoomDoesNotExist() {
        when(roomSimulationService.startShockFlatline("MISS01", userId))
                .thenThrow(new NotFoundException("Room niet gevonden: MISS01"));

        assertThatThrownBy(() -> createService().deliverShock(new DefibrillatorShockRequest(150, "MISS01"), userId))
                .isInstanceOf(NotFoundException.class);

        verifyNoInteractions(scheduler, vitalsRepository, messaging);
    }
}
