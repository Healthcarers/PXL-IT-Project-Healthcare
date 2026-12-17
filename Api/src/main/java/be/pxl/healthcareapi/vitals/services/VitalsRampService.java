package be.pxl.healthcareapi.vitals.services;

import be.pxl.healthcareapi.defibrillator.dto.PacingStatusResponse;
import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.vitals.repository.VitalsRepository;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;

@Service
public class VitalsRampService {
    private static final String VITALS_TOPIC = "/topic/vitals";
    static final double TICK_S = 0.1;

    private static final double HR_PER_S = 5;
    private static final double SPO2_PER_S = 2;
    private static final double RESP_PER_S = 1;
    private static final double ETCO2_PER_S = 2;
    private static final double AMP_PER_S = 0.5;
    private static final double IBP_PER_S = 10;
    private static final double TEMP_PER_S = 0.2;

    public record ShockResult(double previousHeartRate, VitalsSnapshot flatline, long heartRateGeneration) {}

    private final VitalsRepository repository;
    private final SimpMessagingTemplate messaging;
    private final AtomicReference<VitalsSnapshot> target;
    private long heartRateGeneration = 0;
    private Long pendingShockGeneration = null;
    private Double pendingShockHeartRate = null;

    public VitalsRampService(VitalsRepository repository, SimpMessagingTemplate messaging) {
        this.repository = repository;
        this.messaging = messaging;
        this.target = new AtomicReference<>(repository.current());
    }

    public synchronized VitalsSnapshot target() {
        return target.get();
    }

    public synchronized void setTarget(VitalsSnapshot newTarget) {
        VitalsSnapshot previous = target.getAndSet(newTarget);
        if (previous == null || Double.compare(previous.heartRate(), newTarget.heartRate()) != 0) {
            heartRateGeneration++;
            pendingShockGeneration = null;
            pendingShockHeartRate = null;
        }
    }

    public synchronized ShockResult startShockFlatline() {
        repository.setPacing(PacingState.OFF);
        VitalsSnapshot current = repository.current();
        double previousHeartRate = (pendingShockGeneration != null
                && pendingShockGeneration == heartRateGeneration
                && pendingShockHeartRate != null)
                ? pendingShockHeartRate
                : (current != null ? current.heartRate() : VitalsSnapshot.defaults().heartRate());
        heartRateGeneration++;
        pendingShockGeneration = heartRateGeneration;
        pendingShockHeartRate = previousHeartRate;
        VitalsSnapshot flatline = repository.update(existing ->
                (existing != null ? existing : VitalsSnapshot.defaults()).withHeartRate(0.0));
        target.updateAndGet(goal -> (goal != null ? goal : flatline).withHeartRate(0.0));
        return new ShockResult(previousHeartRate, flatline, heartRateGeneration);
    }

    /**
     * Herstelt zowel de live hartfrequentie als het ramp-doel direct naar de pre-schok waarde
     * zodat de hartfrequentie na de flatline niet omhoog rampt.
     */
    public synchronized VitalsSnapshot finishShockRecovery(long expectedGeneration, double recoveredHeartRate) {
        if (heartRateGeneration != expectedGeneration) {
            return null;
        }
        pendingShockGeneration = null;
        pendingShockHeartRate = null;
        VitalsSnapshot restored = repository.update(existing ->
                (existing != null ? existing : VitalsSnapshot.defaults()).withHeartRate(recoveredHeartRate));
        target.updateAndGet(goal -> (goal != null ? goal : restored).withHeartRate(recoveredHeartRate));
        return restored;
    }

    public synchronized VitalsSnapshot updateTarget(UnaryOperator<VitalsSnapshot> change) {
        VitalsSnapshot next = change.apply(target.get());
        setTarget(next);
        return next;
    }

    public synchronized PacingStatusResponse updatePacing(PacingState next) {
        PacingState saved = repository.setPacing(next);
        VitalsSnapshot current = repository.current();
        double intrinsicHr = current != null ? current.heartRate() : VitalsSnapshot.defaults().heartRate();
        return PacingStatusResponse.from(saved, intrinsicHr);
    }

    public synchronized VitalsSnapshot effectiveCurrent() {
        VitalsSnapshot current = repository.current();
        if (current == null) {
            return VitalsSnapshot.defaults();
        }
        PacingState pacing = repository.pacing();
        if (pacing != null && pacing.hasCapture(current.heartRate())) {
            return current.withHeartRate(pacing.ratePpm());
        }
        return current;
    }

    @Scheduled(fixedRate = 100)
    public synchronized void tick() {
        VitalsSnapshot goal = target.get();
        VitalsSnapshot before = repository.current();
        PacingState pacing = repository.pacing() != null ? repository.pacing() : PacingState.OFF;
        VitalsSnapshot beforeEffective = pacing.hasCapture(before.heartRate())
                ? before.withHeartRate(pacing.ratePpm())
                : before;

        VitalsSnapshot after = repository.update(current -> step(current, goal));
        if (!after.equals(before)) {
            VitalsSnapshot afterEffective = pacing.hasCapture(after.heartRate())
                    ? after.withHeartRate(pacing.ratePpm())
                    : after;
            if (!afterEffective.equals(beforeEffective)) {
                messaging.convertAndSend(VITALS_TOPIC, VitalsResponse.from(afterEffective));
            }
        }
    }

    public static VitalsSnapshot step(VitalsSnapshot c, VitalsSnapshot goal) {
        return new VitalsSnapshot(
                approach(c.heartRate(), goal.heartRate(), HR_PER_S * TICK_S),
                approach(c.spo2(), goal.spo2(), SPO2_PER_S * TICK_S),
                approach(c.respRate(), goal.respRate(), RESP_PER_S * TICK_S),
                approach(c.etco2(), goal.etco2(), ETCO2_PER_S * TICK_S),
                approach(c.ampScale(), goal.ampScale(), AMP_PER_S * TICK_S),
                approach(c.sysIbp(), goal.sysIbp(), IBP_PER_S * TICK_S),
                approach(c.diasIbp(), goal.diasIbp(), IBP_PER_S * TICK_S),
                approach(c.temperature(), goal.temperature(), TEMP_PER_S * TICK_S)
        );
    }

    static double approach(double current, double target, double maxStep) {
        double delta = target - current;
        if (Math.abs(delta) <= maxStep) return target;
        double next = current + Math.signum(delta) * maxStep;
        return Math.round(next * 100.0) / 100.0;
    }
}
