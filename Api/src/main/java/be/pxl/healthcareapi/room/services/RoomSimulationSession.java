package be.pxl.healthcareapi.room.services;

import be.pxl.healthcareapi.room.dto.RoomScenarioResponse;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.dto.RhythmInfo;

import java.util.function.LongSupplier;

final class RoomSimulationSession {
    RoomScenarioResponse scenario;
    VitalsSnapshot initial;
    VitalsSnapshot vitals;
    VitalsSnapshot targetVitals;
    RhythmType initialRhythm = RhythmType.SINUS;
    RhythmType rhythm = RhythmType.SINUS;
    PacingState pacing = PacingState.OFF;
    RoomScenarioResponse pendingScenario;
    VitalsSnapshot pendingInitial;
    VitalsSnapshot pendingVitals;
    RhythmType pendingInitialRhythm = RhythmType.SINUS;
    RhythmType pendingRhythm = RhythmType.SINUS;
    RoomSimulationService.Status status = RoomSimulationService.Status.READY;
    long elapsed;
    long startedAt;
    long shockSequence;
    Double pendingShockRecoveryHeartRate;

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

    boolean isPacingCaptured() {
        return pacing.hasCapture(vitals.heartRate());
    }

    VitalsSnapshot effectiveVitals() {
        return isPacingCaptured() ? vitals.withHeartRate(pacing.ratePpm()) : vitals;
    }

    synchronized RoomSimulationService.State state(LongSupplier clock) {
        return new RoomSimulationService.State(scenario, status, elapsedMillis(clock),
                VitalsResponse.from(effectiveVitals()), RhythmInfo.from(rhythm));
    }

    synchronized RoomSimulationService.State lecturerState(LongSupplier clock) {
        if (pendingScenario != null) {
            return new RoomSimulationService.State(pendingScenario, RoomSimulationService.Status.READY,
                    0, VitalsResponse.from(pendingVitals), RhythmInfo.from(pendingRhythm));
        }
        return new RoomSimulationService.State(scenario, status, elapsedMillis(clock),
                VitalsResponse.from(targetVitals), RhythmInfo.from(rhythm));
    }

    void activatePending() {
        scenario = pendingScenario;
        initial = pendingInitial;
        vitals = pendingVitals;
        targetVitals = pendingVitals;
        initialRhythm = pendingInitialRhythm;
        rhythm = pendingRhythm;
        pacing = PacingState.OFF;
        status = RoomSimulationService.Status.READY;
        elapsed = 0;
        shockSequence++;
        pendingShockRecoveryHeartRate = null;
        pendingScenario = null;
        pendingInitial = null;
        pendingVitals = null;
        pendingInitialRhythm = RhythmType.SINUS;
        pendingRhythm = RhythmType.SINUS;
    }
}
