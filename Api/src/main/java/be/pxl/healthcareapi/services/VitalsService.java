package be.pxl.healthcareapi.services;

import be.pxl.healthcareapi.domein.VitalsSnapshot;
import be.pxl.healthcareapi.domein.rhythm.HeartRateRange;
import be.pxl.healthcareapi.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.dto.VitalsResponse;
import be.pxl.healthcareapi.dto.VitalsUpdateRequest;
import be.pxl.healthcareapi.repositories.VitalsRepository;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.util.function.ToDoubleFunction;

@Service
public class VitalsService {
    private final VitalsRepository vitalsRepository;
    private final VitalsRampService ramp;
    private final RhythmService rhythm;

    public VitalsService(VitalsRepository vitalsRepository, VitalsRampService ramp, RhythmService rhythm) {
        this.vitalsRepository = vitalsRepository;
        this.ramp = ramp;
        this.rhythm = rhythm;
    }

    public VitalsSnapshot get() {
        return vitalsRepository.current();
    }

    public VitalsSnapshot update(VitalsUpdateRequest req) {
        HeartRateRange range = rhythm.current().heartRate();
        return ramp.updateTarget(base -> applyValues(req, base, range));
    }

    static VitalsSnapshot initialSnapshot(VitalsUpdateRequest req) {
        return applyValues(req, null, RhythmType.SINUS.heartRate());
    }

    private static VitalsSnapshot applyValues(VitalsUpdateRequest req, VitalsSnapshot current, HeartRateRange range) {
        return new VitalsSnapshot(
                resolveValue("heartRate", req.heartRate(), current, VitalsSnapshot::heartRate, 0, 220),
                resolveValue("spo2", req.spo2(), current, VitalsSnapshot::spo2, 0, 100),
                resolveValue("respRate", req.respRate(), current, VitalsSnapshot::respRate, 0, 60),
                resolveValue("etco2", req.etco2(), current, VitalsSnapshot::etco2, 0, 100),
                resolveValue("ampScale", req.ampScale(), current, VitalsSnapshot::ampScale, 0.1, 3),
                resolveValue("sysIbp", req.sysIbp(), current, VitalsSnapshot::sysIbp, 0, 300),
                resolveValue("diasIbp", req.diasIbp(), current, VitalsSnapshot::diasIbp, 0, 300),
                resolveValue("temperature",
                        req.temperature() == null && current == null ? Double.valueOf(VitalsSnapshot.DEFAULT_TEMPERATURE) : req.temperature(),
                        current, VitalsSnapshot::temperature, 20, 45)
        );
    }

    private static double resolveValue(String name, Double value, VitalsSnapshot current,
                                       ToDoubleFunction<VitalsSnapshot> existingValue, double min, double max) {
        if (value == null) {
            if (current == null) {
                throw new IllegalArgumentException(name + " is verplicht");
            }
            return existingValue.applyAsDouble(current);
        }
        if (!Double.isFinite(value) || value < min || value > max) {
            throw new IllegalArgumentException(
                    name + " moet liggen tussen " + min + " en " + max
            );
        }
        return value;
    }

    private static double resolveHeartRate(Double value, VitalsSnapshot current, HeartRateRange range) {
        if (value != null && value == 0) return 0;
        return resolveValue("heartRate", value, current, VitalsSnapshot::heartRate, range.min(), range.max());
    }
}
