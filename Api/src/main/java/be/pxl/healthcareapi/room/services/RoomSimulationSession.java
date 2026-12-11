package be.pxl.healthcareapi.room.services;

import be.pxl.healthcareapi.room.dto.RoomScenarioResponse;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;

import java.util.function.LongSupplier;

final class RoomSimulationSession {
    RoomScenarioResponse scenario;
    VitalsSnapshot initial;
    VitalsSnapshot vitals;
    VitalsSnapshot targetVitals;
    RoomScenarioResponse pendingScenario;
    VitalsSnapshot pendingInitial;
    VitalsSnapshot pendingVitals;
    RoomSimulationService.Status status = RoomSimulationService.Status.READY;
    long elapsed;
    long startedAt;
    long shockSequence;
    Double pendingShockRecoveryHeartRate;
    Double shockRecoveryTargetHeartRate;

    RoomSimulationSession(RoomScenarioResponse scenario, VitalsSnapshot initial) {
        this.scenario = scenario;
        this.initial = initial;
        this.vitals = initial;
        this.targetVitals = initial;
    }

    long elapsedMillis(LongSupplier clock) {
        return elapsed + (status == RoomSimulationService.Status.RUNNING
                ? Math.max(0, clock.getAsLong() - startedAt) : 0);
    }

    synchronized RoomSimulationService.State state(LongSupplier clock) {
        return new RoomSimulationService.State(scenario, status, elapsedMillis(clock), VitalsResponse.from(vitals));
    }

    synchronized RoomSimulationService.State lecturerState(LongSupplier clock) {
        if (pendingScenario != null) {
            return new RoomSimulationService.State(pendingScenario, RoomSimulationService.Status.READY,
                    0, VitalsResponse.from(pendingVitals));
        }
        return new RoomSimulationService.State(scenario, status, elapsedMillis(clock), VitalsResponse.from(targetVitals));
    }

    void activatePending() {
        scenario = pendingScenario;
        initial = pendingInitial;
        vitals = pendingVitals;
        targetVitals = pendingVitals;
        status = RoomSimulationService.Status.READY;
        elapsed = 0;
        shockSequence++;
        pendingShockRecoveryHeartRate = null;
        shockRecoveryTargetHeartRate = null;
        pendingScenario = null;
        pendingInitial = null;
        pendingVitals = null;
    }
}
