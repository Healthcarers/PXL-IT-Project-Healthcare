package be.pxl.healthcareapi.services;

import be.pxl.healthcareapi.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.dto.RhythmInfo;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

@Service
public class RhythmService {
    static final String RHYTHM_TOPIC = "/topic/rhythm";

    private final VitalsRampService ramp;
    private final SimpMessagingTemplate messaging;
    private volatile RhythmType current = RhythmType.SINUS;

    public RhythmService(VitalsRampService ramp, SimpMessagingTemplate messaging) {
        this.ramp = ramp;
        this.messaging = messaging;
    }

    public RhythmType current() {
        return current;
    }

    public synchronized void set(RhythmType type) {
        current = type;
        double defaultBpm = type.heartRate().defaultBpm();
        ramp.updateTarget(t -> t.withHeartRate(defaultBpm));
        messaging.convertAndSend(RHYTHM_TOPIC, RhythmInfo.from(type));
    }
}
