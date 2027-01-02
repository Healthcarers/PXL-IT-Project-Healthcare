package be.pxl.healthcareapi.monitorLayout.dto;

import be.pxl.healthcareapi.monitorLayout.domein.MonitorLayout;
import jakarta.validation.constraints.NotNull;

public record UpdateMonitorLayoutRequest(@NotNull(message = "Layout is verplicht") MonitorLayout layout) {
}
