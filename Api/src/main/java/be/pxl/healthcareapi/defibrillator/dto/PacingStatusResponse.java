package be.pxl.healthcareapi.defibrillator.dto;

import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;

public record PacingStatusResponse(
        boolean active,
        int ratePpm,
        int currentMa,
        boolean capturing,
        double effectiveHeartRate
) {
    public static PacingStatusResponse from(PacingState pacing, double intrinsicHeartRate) {
        PacingState safe = pacing == null ? PacingState.OFF : pacing;
        return new PacingStatusResponse(
                safe.active(),
                safe.ratePpm(),
                safe.currentMa(),
                safe.hasCapture(intrinsicHeartRate),
                safe.effectiveHeartRate(intrinsicHeartRate)
        );
    }
}
