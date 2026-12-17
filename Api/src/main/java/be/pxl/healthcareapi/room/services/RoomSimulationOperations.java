package be.pxl.healthcareapi.room.services;

import be.pxl.healthcareapi.defibrillator.dto.PacingStatusResponse;
import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.dto.RhythmInfo;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.vitals.dto.VitalsUpdateRequest;

import java.util.Map;
import java.util.UUID;

public interface RoomSimulationOperations {
    RoomSimulationService.State get(String code, UUID userId);

    VitalsResponse getVitals(String code, UUID userId);

    RhythmInfo getRhythm(String code, UUID userId);

    PacingStatusResponse getPacing(String code, UUID userId);

    PacingStatusResponse updatePacing(String code, UUID userId, PacingState pacing);

    RoomSimulationService.State load(String code, UUID userId, UUID scenarioId);

    RoomSimulationService.State control(String code, UUID userId, RoomSimulationService.Action action);

    RoomSimulationService.State updateRhythm(String code, UUID userId, RhythmType type);

    RoomSimulationService.State updateVitals(String code, UUID userId, VitalsUpdateRequest update);

    Map<String, RoomSimulationService.StreamState> streamingStates();

    Map<String, VitalsSnapshot> streamingSnapshots();

    void endAfterCommit(String code);

    RoomSimulationService.ShockFlatlineResult startShockFlatline(String code, UUID userId);

    void finishShockRecovery(String roomCode, long expectedSequence, double recoveredHeartRate);
}
