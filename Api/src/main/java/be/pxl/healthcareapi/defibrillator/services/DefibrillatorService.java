package be.pxl.healthcareapi.defibrillator.services;

import be.pxl.healthcareapi.defibrillator.dto.DefibrillatorPacingRequest;
import be.pxl.healthcareapi.defibrillator.dto.DefibrillatorShockRequest;
import be.pxl.healthcareapi.defibrillator.dto.PacingStatusResponse;
import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.vitals.services.VitalsRampService;
import be.pxl.healthcareapi.room.services.RoomSimulationOperations;
import be.pxl.healthcareapi.room.services.RoomSimulationService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Verwerkt defibrillatorschokken voor zowel room-simulaties als de globale monitor:
 * zet de hartslag direct op 0 (flatline) en herstelt na 2 seconden direct terug naar de
 * hartfrequentie van vóór de schok, met behoud van overige vitale parameters.
 */
@Service
public class DefibrillatorService {
    private static final Logger log = LoggerFactory.getLogger(DefibrillatorService.class);
    private static final String VITALS_TOPIC = "/topic/vitals";
    private static final String PACING_TOPIC = "/topic/pacing";
    private static final String GLOBAL_RECOVERY_KEY = "__GLOBAL__";
    public static final Duration DEFAULT_RECOVERY_DELAY = Duration.ofSeconds(2);

    private record ScheduledRecovery(long sequence, ScheduledFuture<?> future) {}

    private final VitalsRampService vitalsRampService;
    private final RoomSimulationOperations roomSimulationService;
    private final SimpMessagingTemplate messaging;
    private final ScheduledExecutorService scheduler;
    private final boolean ownsScheduler;
    private final Duration recoveryDelay;

    private final Object globalShockLock = new Object();
    private final AtomicLong globalShockSequence = new AtomicLong(0);
    private final Map<String, ScheduledRecovery> pendingRecoveries = new ConcurrentHashMap<>();

    @Autowired
    public DefibrillatorService(VitalsRampService vitalsRampService,
                                RoomSimulationOperations roomSimulationService,
                                SimpMessagingTemplate messaging) {
        this(vitalsRampService,
                roomSimulationService,
                messaging,
                createDefaultScheduler(),
                true,
                DEFAULT_RECOVERY_DELAY);
    }

    DefibrillatorService(VitalsRampService vitalsRampService,
                         RoomSimulationOperations roomSimulationService,
                         SimpMessagingTemplate messaging,
                         ScheduledExecutorService scheduler,
                         Duration recoveryDelay) {
        this(vitalsRampService, roomSimulationService, messaging, scheduler, false, recoveryDelay);
    }

    private DefibrillatorService(VitalsRampService vitalsRampService,
                                 RoomSimulationOperations roomSimulationService,
                                 SimpMessagingTemplate messaging,
                                 ScheduledExecutorService scheduler,
                                 boolean ownsScheduler,
                                 Duration recoveryDelay) {
        this.vitalsRampService = vitalsRampService;
        this.roomSimulationService = roomSimulationService;
        this.messaging = messaging;
        this.scheduler = scheduler;
        this.ownsScheduler = ownsScheduler;
        this.recoveryDelay = recoveryDelay;
    }

    private static ScheduledExecutorService createDefaultScheduler() {
        return Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "defib-recovery");
            thread.setDaemon(true);
            return thread;
        });
    }

    @PreDestroy
    public void shutdown() {
        pendingRecoveries.forEach((ignored, recovery) -> {
            if (recovery.future() != null) {
                recovery.future().cancel(false);
            }
        });
        pendingRecoveries.clear();
        if (ownsScheduler) {
            scheduler.shutdownNow();
        }
    }

    /**
     * Dien een defibrillatorschok toe voor de ingelogde gebruiker: zet de hartslag direct
     * op 0 (flatline) en plant herstel na de geconfigureerde pauze in.
     */
    public VitalsSnapshot deliverShock(DefibrillatorShockRequest request, UUID userId) {
        if (request == null || request.energyJoules() == null) {
            throw new IllegalArgumentException("Energie in joules is verplicht");
        }

        if (request.roomCode() != null && !request.roomCode().isBlank()) {
            return deliverRoomShock(request.roomCode().trim(), userId);
        }
        return deliverGlobalShock();
    }

    /**
     * Stelt actieve transcutane hartstimulatie (pacing) in voor een room-simulatie of de globale monitor.
     */
    public PacingStatusResponse updatePacing(DefibrillatorPacingRequest request, UUID userId) {
        if (request == null || request.active() == null || request.ratePpm() == null || request.currentMa() == null) {
            throw new IllegalArgumentException("Pacing-instellingen (status, frequentie en stroomsterkte) zijn verplicht");
        }

        PacingState pacing = new PacingState(request.active(), request.ratePpm(), request.currentMa());
        if (request.roomCode() != null && !request.roomCode().isBlank()) {
            return roomSimulationService.updatePacing(request.roomCode().trim(), userId, pacing);
        }

        synchronized (globalShockLock) {
            PacingStatusResponse status = vitalsRampService.updatePacing(pacing);
            broadcastGlobal(vitalsRampService.effectiveCurrent());
            messaging.convertAndSend(PACING_TOPIC, status);
            return status;
        }
    }

    int pendingRecoveryCount() {
        return pendingRecoveries.size();
    }

    private VitalsSnapshot deliverRoomShock(String roomCode, UUID userId) {
        RoomSimulationService.ShockFlatlineResult result =
                roomSimulationService.startShockFlatline(roomCode, userId);

        scheduleRecovery(result.roomCode(), result.shockSequence(), () ->
                roomSimulationService.finishShockRecovery(
                        result.roomCode(),
                        result.shockSequence(),
                        result.preShockHeartRate()
                )
        );
        return result.flatline();
    }

    private VitalsSnapshot deliverGlobalShock() {
        synchronized (globalShockLock) {
            long sequence = globalShockSequence.incrementAndGet();
            VitalsRampService.ShockResult result = vitalsRampService.startShockFlatline();
            broadcastGlobal(result.flatline());
            messaging.convertAndSend(PACING_TOPIC, PacingStatusResponse.from(PacingState.OFF, 0.0));

            scheduleRecovery(GLOBAL_RECOVERY_KEY, sequence, () ->
                    completeGlobalRecovery(sequence, result.heartRateGeneration(), result.previousHeartRate())
            );
            return result.flatline();
        }
    }

    private void scheduleRecovery(String key, long sequence, Runnable task) {
        pendingRecoveries.compute(key, (ignored, existing) -> {
            if (existing != null && existing.sequence() > sequence) {
                return existing;
            }
            if (existing != null && existing.future() != null) {
                existing.future().cancel(false);
            }
            ScheduledFuture<?> nextFuture = scheduler.schedule(() -> {
                try {
                    safeRun(task);
                } finally {
                    pendingRecoveries.computeIfPresent(key,
                            (ignoredKey, current) -> current.sequence() == sequence ? null : current);
                }
            }, recoveryDelay.toMillis(), TimeUnit.MILLISECONDS);
            return new ScheduledRecovery(sequence, nextFuture);
        });
    }

    private void completeGlobalRecovery(long sequence, long heartRateGeneration, double recoveredHeartRate) {
        synchronized (globalShockLock) {
            if (globalShockSequence.get() != sequence) {
                return;
            }
            VitalsSnapshot restored = vitalsRampService.finishShockRecovery(heartRateGeneration, recoveredHeartRate);
            if (restored != null) {
                broadcastGlobal(restored);
            }
        }
    }

    private void safeRun(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            log.error("Herstel van hartritme na defibrillatorschok is mislukt", exception);
        }
    }

    private void broadcastGlobal(VitalsSnapshot snapshot) {
        messaging.convertAndSend(VITALS_TOPIC, VitalsResponse.from(snapshot));
    }
}
