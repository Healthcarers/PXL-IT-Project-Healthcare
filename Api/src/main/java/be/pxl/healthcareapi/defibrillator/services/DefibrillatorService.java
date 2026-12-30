package be.pxl.healthcareapi.defibrillator.services;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.defibrillator.dto.DefibrillatorShockRequest;
import be.pxl.healthcareapi.room.services.RoomSimulationOperations;
import be.pxl.healthcareapi.room.services.RoomSimulationService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Verwerkt defibrillatorschokken voor room-simulaties:
 * zet de hartslag direct op 0 (flatline) en herstelt na 2 seconden direct terug naar de
 * hartfrequentie van vóór de schok, met behoud van overige vitale parameters.
 */
@Service
public class DefibrillatorService {
    private static final Logger log = LoggerFactory.getLogger(DefibrillatorService.class);
    public static final Duration DEFAULT_RECOVERY_DELAY = Duration.ofSeconds(2);

    private record ScheduledRecovery(long sequence, ScheduledFuture<?> future) {}

    private final RoomSimulationOperations roomSimulationService;
    private final ScheduledExecutorService scheduler;
    private final boolean ownsScheduler;
    private final Duration recoveryDelay;

    private final Map<String, ScheduledRecovery> pendingRecoveries = new ConcurrentHashMap<>();

    @Autowired
    public DefibrillatorService(RoomSimulationOperations roomSimulationService) {
        this(roomSimulationService,
                createDefaultScheduler(),
                true,
                DEFAULT_RECOVERY_DELAY);
    }

    DefibrillatorService(RoomSimulationOperations roomSimulationService,
                         ScheduledExecutorService scheduler,
                         Duration recoveryDelay) {
        this(roomSimulationService, scheduler, false, recoveryDelay);
    }

    private DefibrillatorService(RoomSimulationOperations roomSimulationService,
                                 ScheduledExecutorService scheduler,
                                 boolean ownsScheduler,
                                 Duration recoveryDelay) {
        this.roomSimulationService = roomSimulationService;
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
        if (request.roomCode() == null || request.roomCode().isBlank()) {
            throw new IllegalArgumentException("Roomcode is verplicht");
        }

        return deliverRoomShock(request.roomCode().trim(), userId);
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

    private void safeRun(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            log.error("Herstel van hartritme na defibrillatorschok is mislukt", exception);
        }
    }
}
