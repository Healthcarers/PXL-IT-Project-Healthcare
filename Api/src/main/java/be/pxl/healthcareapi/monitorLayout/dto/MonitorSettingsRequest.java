package be.pxl.healthcareapi.monitorLayout.dto;

import be.pxl.healthcareapi.monitorLayout.domein.RoomMonitorSettings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

public record MonitorSettingsRequest(
        @NotNull @Valid Graphs graphs,
        @NotNull @Valid NumericValues numericValues,
        @NotNull Boolean showControlsPanel
) {
    @AssertTrue(message = "Selecteer minstens één grafiek")
    public boolean hasSelectedGraph() {
        return graphs == null
                || Boolean.TRUE.equals(graphs.ecg())
                || Boolean.TRUE.equals(graphs.spo2())
                || Boolean.TRUE.equals(graphs.etco2())
                || Boolean.TRUE.equals(graphs.ibp());
    }

    public RoomMonitorSettings toDomain() {
        return new RoomMonitorSettings(
                graphs.ecg(),
                graphs.spo2(),
                graphs.etco2(),
                graphs.ibp(),
                numericValues.ecg(),
                numericValues.spo2(),
                numericValues.etco2(),
                numericValues.ibp(),
                showControlsPanel
        );
    }

    public record Graphs(
            @NotNull Boolean ecg,
            @NotNull Boolean spo2,
            @NotNull Boolean etco2,
            @NotNull Boolean ibp
    ) {
    }

    public record NumericValues(
            @NotNull Boolean ecg,
            @NotNull Boolean spo2,
            @NotNull Boolean etco2,
            @NotNull Boolean ibp
    ) {
    }
}
