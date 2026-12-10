package be.pxl.healthcareapi.defibrillator.services;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.defibrillator.dto.DefibrillatorShockRequest;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.vitals.repository.VitalsRepository;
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
 * zet de hartslag direct op 0 (flatline) en herstelt na 2 seconden naar de
 * gezonde scenario-basiswaarde of naar {@link VitalsSnapshot#defaults()}.
 */
@Service
public class DefibrillatorService {
    private static final Logger log = LoggerFactory.getLogger(DefibrillatorService.class);
    private static final String VITALS_TOPIC = "/topic/vitals";
    private static final String GLOBAL_RECOVERY_KEY = "__GLOBAL__";
    public static final Duration DEFAULT_RECOVERY_DELAY = Duration.ofSeconds(2);

    private static final double MIN_HEALTHY_HEART_RATE = 50.0;
    private static final double MAX_HEALTHY_HEART_RATE = 110.0;
    private static final double MIN_HEALTHY_AMP_SCALE = 0.5;
    private static final double MIN_HEALTHY_SPO2 = 90.0;
    private static final double MIN_HEALTHY_SYS_IBP = 80.0;

    private record ScheduledRecovery(long sequence, ScheduledFuture<?> future) {}

    private final VitalsRepository vitalsRepository;
    private final RoomSimulationOperations roomSimulationService;
    private final SimpMessagingTemplate messaging;
    private final ScheduledExecutorService scheduler;
    private final boolean ownsScheduler;
    private final Duration recoveryDelay;

    private final Object globalShockLock = new Object();
    private final AtomicLong globalShockSequence = new AtomicLong(0);
    private final Map<String, ScheduledRecovery> pendingRecoveries = new ConcurrentHashMap<>();

    @Autowired
    public DefibrillatorService(VitalsRepository vitalsRepository,
                                RoomSimulationOperations roomSimulationService,
                                SimpMessagingTemplate messaging) {
        this(vitalsRepository,
                roomSimulationService,
                messaging,
                createDefaultScheduler(),
                true,
                DEFAULT_RECOVERY_DELAY);
    }

    DefibrillatorService(VitalsRepository vitalsRepository,
                         RoomSimulationOperations roomSimulationService,
                         SimpMessagingTemplate messaging,
                         ScheduledExecutorService scheduler,
                         Duration recoveryDelay) {
        this(vitalsRepository, roomSimulationService, messaging, scheduler, false, recoveryDelay);
    }

    private DefibrillatorService(VitalsRepository vitalsRepository,
                                 RoomSimulationOperations roomSimulationService,
                                 SimpMessagingTemplate messaging,
                                 ScheduledExecutorService scheduler,
                                 boolean ownsScheduler,
                                 Duration recoveryDelay) {
        this.vitalsRepository = vitalsRepository;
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

    static boolean isHealthyBaseline(VitalsSnapshot vitals) {
        return vitals != null
                && vitals.heartRate() >= MIN_HEALTHY_HEART_RATE
                && vitals.heartRate() <= MAX_HEALTHY_HEART_RATE
                && vitals.ampScale() >= MIN_HEALTHY_AMP_SCALE
                && vitals.spo2() >= MIN_HEALTHY_SPO2
                && vitals.sysIbp() >= MIN_HEALTHY_SYS_IBP;
    }

    static VitalsSnapshot resolveRecoveryTarget(VitalsSnapshot baseline) {
        return isHealthyBaseline(baseline) ? baseline : VitalsSnapshot.defaults();
    }

    int pendingRecoveryCount() {
        return pendingRecoveries.size();
    }

    private VitalsSnapshot deliverRoomShock(String roomCode, UUID userId) {
        RoomSimulationService.ShockFlatlineResult result =
                roomSimulationService.startShockFlatline(roomCode, userId);
        VitalsSnapshot recoveryTarget = resolveRecoveryTarget(result.scenarioBaseline());

        scheduleRecovery(result.roomCode(), result.shockSequence(), () ->
                roomSimulationService.finishShockRecovery(
                        result.roomCode(),
                        result.shockSequence(),
                        recoveryTarget
                )
        );
        return result.flatline();
    }

    private VitalsSnapshot deliverGlobalShock() {
        VitalsSnapshot recoveryTarget = VitalsSnapshot.defaults();
        synchronized (globalShockLock) {
            long sequence = globalShockSequence.incrementAndGet();
            VitalsSnapshot flatline = vitalsRepository.update(current -> withHeartRate(current, 0.0));
            broadcastGlobal(flatline);

            scheduleRecovery(GLOBAL_RECOVERY_KEY, sequence, () ->
                    completeGlobalRecovery(sequence, recoveryTarget)
            );
            return flatline;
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

    private void completeGlobalRecovery(long sequence, VitalsSnapshot recoveryTarget) {
        synchronized (globalShockLock) {
            if (globalShockSequence.get() != sequence) {
                return;
            }
            VitalsSnapshot restored = vitalsRepository.update(ignored -> recoveryTarget);
            broadcastGlobal(restored);
        }
    }

    private void safeRun(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            log.error("Herstel van hartritme na defibrillatorschok is mislukt", exception);
        }
    }

    private static VitalsSnapshot withHeartRate(VitalsSnapshot current, double heartRate) {
        VitalsSnapshot base = current != null ? current : VitalsSnapshot.defaults();
        return new VitalsSnapshot(
                heartRate,
                base.spo2(),
                base.respRate(),
                base.etco2(),
                base.ampScale(),
                base.sysIbp(),
                base.diasIbp(),
                base.temperature()
        );
    }

    private void broadcastGlobal(VitalsSnapshot snapshot) {
        messaging.convertAndSend(VITALS_TOPIC, VitalsResponse.from(snapshot));
    }
}
