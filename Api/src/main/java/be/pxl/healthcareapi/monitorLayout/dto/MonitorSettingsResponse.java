package be.pxl.healthcareapi.monitorLayout.dto;

import be.pxl.healthcareapi.monitorLayout.domein.RoomMonitorSettings;

public record MonitorSettingsResponse(
        Graphs graphs,
        NumericValues numericValues,
        boolean showControlsPanel
) {
    public static MonitorSettingsResponse from(RoomMonitorSettings settings) {
        return new MonitorSettingsResponse(
                new Graphs(
                        Boolean.TRUE.equals(settings.getEcg()),
                        Boolean.TRUE.equals(settings.getSpo2()),
                        Boolean.TRUE.equals(settings.getEtco2()),
                        Boolean.TRUE.equals(settings.getIbp())
                ),
                new NumericValues(
                        Boolean.TRUE.equals(settings.getEcgNumericValues()),
                        Boolean.TRUE.equals(settings.getSpo2NumericValues()),
                        Boolean.TRUE.equals(settings.getEtco2NumericValues()),
                        Boolean.TRUE.equals(settings.getIbpNumericValues())
                ),
                Boolean.TRUE.equals(settings.getShowControlsPanel())
        );
    }

    public record Graphs(boolean ecg, boolean spo2, boolean etco2, boolean ibp) {
    }

    public record NumericValues(boolean ecg, boolean spo2, boolean etco2, boolean ibp) {
    }
}
