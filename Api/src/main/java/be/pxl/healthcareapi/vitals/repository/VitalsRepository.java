package be.pxl.healthcareapi.vitals.repository;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import org.springframework.stereotype.Repository;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;

@Repository
public class VitalsRepository {
    private final AtomicReference<VitalsSnapshot> current =
            new AtomicReference<>(VitalsSnapshot.defaults());
    private final AtomicReference<PacingState> pacing =
            new AtomicReference<>(PacingState.OFF);

    public VitalsSnapshot current() {
        return current.get();
    }

    public VitalsSnapshot update(UnaryOperator<VitalsSnapshot> change) {
        return current.updateAndGet(change);
    }

    public PacingState pacing() {
        return pacing.get();
    }

    public PacingState setPacing(PacingState next) {
        PacingState safe = next == null ? PacingState.OFF : next;
        pacing.set(safe);
        return safe;
    }
}
