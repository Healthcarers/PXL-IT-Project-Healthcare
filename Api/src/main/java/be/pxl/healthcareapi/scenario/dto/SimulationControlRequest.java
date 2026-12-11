package be.pxl.healthcareapi.scenario.dto;

import be.pxl.healthcareapi.room.services.RoomSimulationService;
import jakarta.validation.constraints.NotNull;

public record SimulationControlRequest(@NotNull RoomSimulationService.Action action) {
}
