package be.pxl.healthcareapi.vitals.dto;

import java.util.Map;

public record TwelveLeadEcgResponse(
        int sampleRate,
        double durationSeconds,
        double heartRate,
        String capturedAt,
        Map<String, double[]> leads
) {}
