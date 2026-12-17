package be.pxl.healthcareapi.vitals.domein.rhythm;

/**
 * Immutabele status van actieve transcutane hartstimulatie (demand pacing).
 *
 * <p>Elektrische capture treedt op wanneer pacing actief is, de stroomsterkte minstens
 * {@link #CAPTURE_THRESHOLD_MA} mA bedraagt en de ingestelde frequentie (ppm) hoger ligt
 * dan de eigen hartslag van de patiënt. Onder de capture-drempel worden wel pacing-spikes
 * op het ECG getoond zonder dat het hartritme meebeweegt.
 */
public record PacingState(boolean active, int ratePpm, int currentMa) {
    public static final int MIN_RATE_PPM = 30;
    public static final int MAX_RATE_PPM = 180;
    public static final int DEFAULT_RATE_PPM = 70;

    public static final int MIN_CURRENT_MA = 0;
    public static final int MAX_CURRENT_MA = 100;
    public static final int DEFAULT_CURRENT_MA = 0;
    public static final int CAPTURE_THRESHOLD_MA = 50;

    public static final PacingState OFF = new PacingState(false, DEFAULT_RATE_PPM, DEFAULT_CURRENT_MA);

    public PacingState {
        if (ratePpm < MIN_RATE_PPM || ratePpm > MAX_RATE_PPM) {
            throw new IllegalArgumentException(
                    "Frequentie moet liggen tussen " + MIN_RATE_PPM + " en " + MAX_RATE_PPM + " ppm");
        }
        if (currentMa < MIN_CURRENT_MA || currentMa > MAX_CURRENT_MA) {
            throw new IllegalArgumentException(
                    "Stroomsterkte moet liggen tussen " + MIN_CURRENT_MA + " en " + MAX_CURRENT_MA + " mA");
        }
    }

    public boolean hasCapture(double intrinsicHeartRate) {
        return active && currentMa >= CAPTURE_THRESHOLD_MA && ratePpm > intrinsicHeartRate;
    }

    public boolean emitsUncapturedSpikes(double intrinsicHeartRate) {
        return active && currentMa > 0 && currentMa < CAPTURE_THRESHOLD_MA && ratePpm > intrinsicHeartRate;
    }

    public double effectiveHeartRate(double intrinsicHeartRate) {
        return hasCapture(intrinsicHeartRate) ? ratePpm : intrinsicHeartRate;
    }
}
