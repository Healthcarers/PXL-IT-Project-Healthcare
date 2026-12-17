package be.pxl.healthcareapi.defibrillator.services;

import be.pxl.healthcareapi.defibrillator.dto.DefibrillatorPacingRequest;
import be.pxl.healthcareapi.defibrillator.dto.DefibrillatorShockRequest;
import be.pxl.healthcareapi.defibrillator.dto.PacingStatusResponse;
import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.exception.NotFoundException;
import be.pxl.healthcareapi.vitals.repository.VitalsRepository;
import be.pxl.healthcareapi.vitals.services.VitalsRampService;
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
    private VitalsRampService vitalsRampService;

    @Mock
    private RoomSimulationOperations roomSimulationService;

    @Mock
    private SimpMessagingTemplate messaging;

    @Mock
    private ScheduledExecutorService scheduler;

    private DefibrillatorService createService() {
        return createService(vitalsRampService);
    }

    private DefibrillatorService createService(VitalsRampService rampService) {
        return new DefibrillatorService(
                rampService,
                roomSimulationService,
                messaging,
                scheduler,
                DefibrillatorService.DEFAULT_RECOVERY_DELAY
        );
    }

    private ScheduledFuture<?> stubScheduledTask() {
        ScheduledFuture<?> future = mock(ScheduledFuture.class);
        doReturn(future).when(scheduler).schedule(any(Runnable.class), eq(2000L), eq(TimeUnit.MILLISECONDS));
        return future;
    }

    @Test
    void deliverRoomShockFlatlinesAndRestoresPreShockHeartRateAndCleansMapAfterTwoSeconds() {
        VitalsSnapshot flatline = new VitalsSnapshot(0, 84, 24, 28, 0.4, 70, 45, 38.2);

        when(roomSimulationService.startShockFlatline("abc123", userId)).thenReturn(
                new RoomSimulationService.ShockFlatlineResult("ABC123", 1L, flatline, 132.0)
        );
        stubScheduledTask();

        DefibrillatorService service = createService();
        VitalsSnapshot immediate = service.deliverShock(new DefibrillatorShockRequest(150, " abc123 "), userId);

        assertThat(immediate).isEqualTo(flatline);
        assertThat(service.pendingRecoveryCount()).isEqualTo(1);
        verify(roomSimulationService).startShockFlatline("abc123", userId);
        verifyNoInteractions(vitalsRampService, messaging);

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(taskCaptor.capture(), eq(2000L), eq(TimeUnit.MILLISECONDS));

        taskCaptor.getValue().run();
        verify(roomSimulationService).finishShockRecovery("ABC123", 1L, 132.0);
        assertThat(service.pendingRecoveryCount()).isZero();
    }

    @Test
    void deliverRoomShockRestoresCriticalPreShockHeartRateInsteadOfDefaults() {
        VitalsSnapshot flatline = new VitalsSnapshot(0, 84, 24, 28, 0.4, 70, 45, 36.5);

        when(roomSimulationService.startShockFlatline("ABC123", userId)).thenReturn(
                new RoomSimulationService.ShockFlatlineResult("ABC123", 2L, flatline, 195.0)
        );
        stubScheduledTask();

        createService().deliverShock(new DefibrillatorShockRequest(200, "ABC123"), userId);

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(taskCaptor.capture(), eq(2000L), eq(TimeUnit.MILLISECONDS));

        taskCaptor.getValue().run();
        verify(roomSimulationService).finishShockRecovery("ABC123", 2L, 195.0);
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
                new RoomSimulationService.ShockFlatlineResult("RM1", 1L, flatline, 75.0),
                new RoomSimulationService.ShockFlatlineResult("RM1", 2L, flatline, 75.0)
        );
        when(roomSimulationService.startShockFlatline("RM2", userId)).thenReturn(
                new RoomSimulationService.ShockFlatlineResult("RM2", 1L, flatline, 75.0)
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
                return new RoomSimulationService.ShockFlatlineResult("RACE01", 1L, flatline, 75.0);
            }
            return new RoomSimulationService.ShockFlatlineResult("RACE01", 2L, flatline, 75.0);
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
                new RoomSimulationService.ShockFlatlineResult("ERR01", 1L, flatline, 75.0)
        );
        doThrow(new RuntimeException("Simulated error"))
                .when(roomSimulationService).finishShockRecovery("ERR01", 1L, 75.0);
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
    void deliverGlobalShockWhenNoRoomCodeSetsFlatlineAndRestoresPreShockHeartRateWithoutRampingBackUp() {
        VitalsRepository realRepo = new VitalsRepository();
        VitalsSnapshot preShock = new VitalsSnapshot(180, 88, 22, 42, 1.2, 95, 62, 38.4);
        realRepo.update(ignored -> preShock);
        VitalsRampService realRamp = new VitalsRampService(realRepo, messaging);
        realRamp.setTarget(preShock);
        stubScheduledTask();

        DefibrillatorService service = createService(realRamp);
        VitalsSnapshot immediate = service.deliverShock(new DefibrillatorShockRequest(150, "  "), userId);

        assertThat(immediate).isEqualTo(preShock.withHeartRate(0.0));
        verifyNoInteractions(roomSimulationService);
        verify(messaging).convertAndSend("/topic/vitals", VitalsResponse.from(immediate));

        // Ramping tick tijdens de 2s flatline mag de hartslag NIET omhoog trekken
        realRamp.tick();
        assertThat(realRepo.current().heartRate()).isZero();

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(taskCaptor.capture(), eq(2000L), eq(TimeUnit.MILLISECONDS));

        taskCaptor.getValue().run();
        // Direct na 2s flatline springt de waarde meteen terug naar pre-shock zonder omhoog te rampen
        assertThat(realRepo.current()).isEqualTo(preShock);
        assertThat(realRamp.target()).isEqualTo(preShock);
        verify(messaging).convertAndSend("/topic/vitals", VitalsResponse.from(preShock));
        assertThat(service.pendingRecoveryCount()).isZero();

        realRamp.tick();
        assertThat(realRepo.current()).isEqualTo(preShock);
    }

    @Test
    void secondGlobalShockCancelsPendingRecoveryAndIgnoresStaleTimer() {
        VitalsRepository realRepo = new VitalsRepository();
        VitalsSnapshot preShock = new VitalsSnapshot(170, 91, 18, 34, 1.1, 108, 68, 37.2);
        realRepo.update(ignored -> preShock);
        VitalsRampService realRamp = new VitalsRampService(realRepo, messaging);
        realRamp.setTarget(preShock);

        ScheduledFuture<?> firstFuture = mock(ScheduledFuture.class);
        ScheduledFuture<?> secondFuture = mock(ScheduledFuture.class);
        doReturn(firstFuture)
                .doReturn(secondFuture)
                .when(scheduler)
                .schedule(any(Runnable.class), eq(2000L), eq(TimeUnit.MILLISECONDS));

        DefibrillatorService service = createService(realRamp);
        service.deliverShock(new DefibrillatorShockRequest(150, null), userId);
        service.deliverShock(new DefibrillatorShockRequest(200, null), userId);

        verify(firstFuture).cancel(false);

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler, times(2)).schedule(taskCaptor.capture(), eq(2000L), eq(TimeUnit.MILLISECONDS));

        taskCaptor.getAllValues().get(0).run();
        assertThat(realRepo.current().heartRate()).isZero();
        assertThat(realRamp.target().heartRate()).isZero();
        assertThat(service.pendingRecoveryCount()).isEqualTo(1);

        taskCaptor.getAllValues().get(1).run();
        assertThat(realRepo.current()).isEqualTo(preShock);
        assertThat(realRamp.target()).isEqualTo(preShock);
        assertThat(service.pendingRecoveryCount()).isZero();

        realRamp.tick();
        assertThat(realRepo.current()).isEqualTo(preShock);
    }

    @Test
    void deliverRoomShockPropagatesNotFoundWhenRoomDoesNotExist() {
        when(roomSimulationService.startShockFlatline("MISS01", userId))
                .thenThrow(new NotFoundException("Room niet gevonden: MISS01"));

        assertThatThrownBy(() -> createService().deliverShock(new DefibrillatorShockRequest(150, "MISS01"), userId))
                .isInstanceOf(NotFoundException.class);

        verifyNoInteractions(scheduler, vitalsRampService, messaging);
    }

    @Test
    void updatePacingDelegatesToRoomSimulationWhenRoomCodeIsProvided() {
        PacingStatusResponse expected = new PacingStatusResponse(true, 75, 60, true, 75.0);
        when(roomSimulationService.updatePacing("ABC123", userId, new PacingState(true, 75, 60)))
                .thenReturn(expected);

        PacingStatusResponse actual = createService()
                .updatePacing(new DefibrillatorPacingRequest(true, 75, 60, " ABC123 "), userId);

        assertThat(actual).isEqualTo(expected);
        verify(roomSimulationService).updatePacing("ABC123", userId, new PacingState(true, 75, 60));
        verifyNoInteractions(vitalsRampService, messaging);
    }

    @Test
    void updateGlobalPacingBroadcastsEffectiveVitalsAndPacingStatus() {
        VitalsRepository realRepo = new VitalsRepository();
        VitalsSnapshot bradycardia = new VitalsSnapshot(35, 96, 14, 38, 1.0, 100, 60, 36.5);
        realRepo.update(ignored -> bradycardia);
        VitalsRampService realRamp = new VitalsRampService(realRepo, messaging);
        realRamp.setTarget(bradycardia);

        DefibrillatorService service = createService(realRamp);
        PacingStatusResponse response = service.updatePacing(
                new DefibrillatorPacingRequest(true, 70, 60, null), userId);

        assertThat(response).isEqualTo(new PacingStatusResponse(true, 70, 60, true, 70.0));
        verify(messaging).convertAndSend("/topic/vitals", VitalsResponse.from(bradycardia.withHeartRate(70.0)));
        verify(messaging).convertAndSend("/topic/pacing", response);
    }
}
