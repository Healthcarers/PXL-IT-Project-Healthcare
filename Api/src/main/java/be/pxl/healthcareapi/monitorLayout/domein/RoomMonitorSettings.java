package be.pxl.healthcareapi.monitorLayout.domein;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.Getter;

@Getter
@Embeddable
public class RoomMonitorSettings {
    @Column(name = "monitor_ecg")
    private Boolean ecg;

    @Column(name = "monitor_spo2")
    private Boolean spo2;

    @Column(name = "monitor_etco2")
    private Boolean etco2;

    @Column(name = "monitor_ibp")
    private Boolean ibp;

    @Column(name = "monitor_ecg_numeric_values")
    private Boolean ecgNumericValues;

    @Column(name = "monitor_spo2_numeric_values")
    private Boolean spo2NumericValues;

    @Column(name = "monitor_etco2_numeric_values")
    private Boolean etco2NumericValues;

    @Column(name = "monitor_ibp_numeric_values")
    private Boolean ibpNumericValues;

    @Column(name = "monitor_controls_panel")
    private Boolean showControlsPanel;

    protected RoomMonitorSettings() {
    }

    public RoomMonitorSettings(
            Boolean ecg,
            Boolean spo2,
            Boolean etco2,
            Boolean ibp,
            Boolean ecgNumericValues,
            Boolean spo2NumericValues,
            Boolean etco2NumericValues,
            Boolean ibpNumericValues,
            Boolean showControlsPanel
    ) {
        this.ecg = ecg;
        this.spo2 = spo2;
        this.etco2 = etco2;
        this.ibp = ibp;
        this.ecgNumericValues = ecgNumericValues;
        this.spo2NumericValues = spo2NumericValues;
        this.etco2NumericValues = etco2NumericValues;
        this.ibpNumericValues = ibpNumericValues;
        this.showControlsPanel = showControlsPanel;
    }

    public static RoomMonitorSettings defaults() {
        return forLayout(MonitorLayout.STANDARD_4_GRAPHS);
    }

    public static RoomMonitorSettings forLayout(MonitorLayout layout) {
        boolean showIbp = layout != MonitorLayout.THREE_GRAPHS;
        boolean showControls = layout == MonitorLayout.MONITOR_WITH_CONTROLS;
        return new RoomMonitorSettings(
                true,
                true,
                true,
                showIbp,
                true,
                true,
                true,
                true,
                showControls
        );
    }

    public RoomMonitorSettings withLayoutDefaults(MonitorLayout layout) {
        RoomMonitorSettings defaults = forLayout(layout);
        return new RoomMonitorSettings(
                valueOrDefault(ecg, defaults.ecg),
                valueOrDefault(spo2, defaults.spo2),
                valueOrDefault(etco2, defaults.etco2),
                valueOrDefault(ibp, defaults.ibp),
                valueOrDefault(ecgNumericValues, defaults.ecgNumericValues),
                valueOrDefault(spo2NumericValues, defaults.spo2NumericValues),
                valueOrDefault(etco2NumericValues, defaults.etco2NumericValues),
                valueOrDefault(ibpNumericValues, defaults.ibpNumericValues),
                valueOrDefault(showControlsPanel, defaults.showControlsPanel)
        );
    }

    public MonitorLayout toLegacyLayout() {
        if (Boolean.TRUE.equals(showControlsPanel)) {
            return MonitorLayout.MONITOR_WITH_CONTROLS;
        }
        if (Boolean.TRUE.equals(ecg)
                && Boolean.TRUE.equals(spo2)
                && Boolean.TRUE.equals(etco2)
                && Boolean.FALSE.equals(ibp)) {
            return MonitorLayout.THREE_GRAPHS;
        }
        return MonitorLayout.STANDARD_4_GRAPHS;
    }

    private static Boolean valueOrDefault(Boolean value, Boolean defaultValue) {
        return value != null ? value : defaultValue;
    }
}
