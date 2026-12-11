package be.pxl.healthcareapi.vitals.services;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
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

    private final VitalsRepository repository;
    private final SimpMessagingTemplate messaging;
    private final AtomicReference<VitalsSnapshot> target;

    public VitalsRampService(VitalsRepository repository, SimpMessagingTemplate messaging) {
        this.repository = repository;
        this.messaging = messaging;
        this.target = new AtomicReference<>(repository.current());
    }

    public VitalsSnapshot target() {
        return target.get();
    }

    public synchronized VitalsSnapshot updateTarget(UnaryOperator<VitalsSnapshot> change) {
        VitalsSnapshot next = change.apply(target.get());
        target.set(next);
        return next;
    }

    @Scheduled(fixedRate = 100)
    public void tick() {
        VitalsSnapshot goal = target.get();
        VitalsSnapshot before = repository.current();

        VitalsSnapshot after = repository.update(current -> step(current, goal));
        if (!after.equals(before)) {
            messaging.convertAndSend(VITALS_TOPIC, VitalsResponse.from(after));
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
