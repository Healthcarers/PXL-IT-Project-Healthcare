package be.pxl.healthcareapi.vitals.services;

import be.pxl.healthcareapi.vitals.dto.TwelveLeadEcgResponse;

import java.util.Optional;

public interface TwelveLeadRecorder {
    Optional<TwelveLeadEcgResponse> snapshot(String roomCode);
}
