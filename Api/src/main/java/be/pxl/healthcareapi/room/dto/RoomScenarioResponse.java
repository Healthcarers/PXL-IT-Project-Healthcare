package be.pxl.healthcareapi.room.dto;

import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.scenario.domein.Scenario;

import java.util.UUID;

public record RoomScenarioResponse(UUID id, String name, VitalsResponse initialVitals) {
    public static RoomScenarioResponse from(Scenario scenario) {
        return new RoomScenarioResponse(scenario.getId(), scenario.getName(),
                VitalsResponse.from(scenario.getInitialVitals()));
    }
}
