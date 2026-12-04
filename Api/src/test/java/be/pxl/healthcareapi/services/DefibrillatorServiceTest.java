package be.pxl.healthcareapi.services;

import be.pxl.healthcareapi.domein.VitalsSnapshot;
import be.pxl.healthcareapi.dto.DefibrillatorShockRequest;
import be.pxl.healthcareapi.dto.VitalsResponse;
import be.pxl.healthcareapi.exception.NotFoundException;
import be.pxl.healthcareapi.repositories.VitalsRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DefibrillatorServiceTest {

    @Mock
    private VitalsRepository vitalsRepository;

    @Mock
    private RoomSimulationService roomSimulationService;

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
    void deliverRoomShockFlatlinesAndRestoresHealthyScenarioBaselineAfterTwoSeconds() {
        VitalsSnapshot flatline = new VitalsSnapshot(0, 91, 22, 30, 0.8, 95, 60, 36.7);
        VitalsSnapshot healthyScenarioBaseline = new VitalsSnapshot(72, 99, 14, 39, 1.2, 118, 76, 36.8);

        when(roomSimulationService.startShockFlatline("abc123")).thenReturn(
                new RoomSimulationService.ShockFlatlineResult("ABC123", 1L, flatline, healthyScenarioBaseline)
        );
        stubScheduledTask();

        VitalsSnapshot immediate = createService().deliverShock(new DefibrillatorShockRequest(150, " abc123 "));

        assertThat(immediate).isEqualTo(flatline);
        verify(roomSimulationService).startShockFlatline("abc123");
        verifyNoInteractions(vitalsRepository, messaging);

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(taskCaptor.capture(), eq(2000L), eq(TimeUnit.MILLISECONDS));

        taskCaptor.getValue().run();
        verify(roomSimulationService).finishShockRecovery("ABC123", 1L, healthyScenarioBaseline);
    }

    @Test
    void deliverRoomShockUsesDefaultsSafetyNetWhenScenarioBaselineIsCritical() {
        VitalsSnapshot flatline = new VitalsSnapshot(0, 84, 24, 28, 0.4, 70, 45, 36.5);
        VitalsSnapshot criticalScenarioBaseline = new VitalsSnapshot(195, 84, 24, 28, 0.4, 70, 45, 36.5);

        when(roomSimulationService.startShockFlatline("ABC123")).thenReturn(
                new RoomSimulationService.ShockFlatlineResult("ABC123", 2L, flatline, criticalScenarioBaseline)
        );
        stubScheduledTask();

        createService().deliverShock(new DefibrillatorShockRequest(200, "ABC123"));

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
        when(roomSimulationService.startShockFlatline("RM1")).thenReturn(
                new RoomSimulationService.ShockFlatlineResult("RM1", 1L, flatline, VitalsSnapshot.defaults()),
                new RoomSimulationService.ShockFlatlineResult("RM1", 2L, flatline, VitalsSnapshot.defaults())
        );
        when(roomSimulationService.startShockFlatline("RM2")).thenReturn(
                new RoomSimulationService.ShockFlatlineResult("RM2", 1L, flatline, VitalsSnapshot.defaults())
        );

        DefibrillatorService service = createService();
        service.deliverShock(new DefibrillatorShockRequest(150, "RM1"));
        service.deliverShock(new DefibrillatorShockRequest(150, "RM2"));
        verify(roomAFuture1, never()).cancel(false);

        service.deliverShock(new DefibrillatorShockRequest(200, "RM1"));
        verify(roomAFuture1).cancel(false);
        verify(roomBFuture, never()).cancel(false);
    }

    @Test
    void deliverGlobalShockWhenNoRoomCodeSetsFlatlineAndRestoresDefaultsAfterTwoSeconds() {
        AtomicReference<VitalsSnapshot> state = stubRepositoryState(
                new VitalsSnapshot(180, 93, 18, 35, 1.0, 110, 70, 36.6)
        );
        stubScheduledTask();

        VitalsSnapshot immediate = createService().deliverShock(new DefibrillatorShockRequest(150, "  "));

        assertThat(immediate.heartRate()).isZero();
        assertThat(immediate.spo2()).isEqualTo(93);
        verifyNoInteractions(roomSimulationService);
        verify(messaging).convertAndSend("/topic/vitals", VitalsResponse.from(immediate));

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(taskCaptor.capture(), eq(2000L), eq(TimeUnit.MILLISECONDS));

        taskCaptor.getValue().run();
        assertThat(state.get()).isEqualTo(VitalsSnapshot.defaults());
        verify(messaging).convertAndSend("/topic/vitals", VitalsResponse.from(VitalsSnapshot.defaults()));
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
        service.deliverShock(new DefibrillatorShockRequest(150, null));
        service.deliverShock(new DefibrillatorShockRequest(200, null));

        verify(firstFuture).cancel(false);

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler, times(2)).schedule(taskCaptor.capture(), eq(2000L), eq(TimeUnit.MILLISECONDS));

        taskCaptor.getAllValues().get(0).run();
        assertThat(state.get().heartRate()).isZero();

        taskCaptor.getAllValues().get(1).run();
        assertThat(state.get()).isEqualTo(VitalsSnapshot.defaults());
    }

    @Test
    void deliverRoomShockPropagatesNotFoundWhenRoomDoesNotExist() {
        when(roomSimulationService.startShockFlatline("MISS01"))
                .thenThrow(new NotFoundException("Room niet gevonden: MISS01"));

        assertThatThrownBy(() -> createService().deliverShock(new DefibrillatorShockRequest(150, "MISS01")))
                .isInstanceOf(NotFoundException.class);

        verifyNoInteractions(scheduler, vitalsRepository, messaging);
    }
}
