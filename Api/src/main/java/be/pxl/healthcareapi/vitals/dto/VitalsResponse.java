package be.pxl.healthcareapi.vitals.dto;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;

public record VitalsResponse(double heartRate, double spo2, double respRate, double etco2, double ampScale,
                             double sysIbp, double diasIbp, double temperature) {
    public static VitalsResponse from(VitalsSnapshot vitals) {
        return new VitalsResponse(vitals.heartRate(), vitals.spo2(), vitals.respRate(), vitals.etco2(),
                vitals.ampScale(), vitals.sysIbp(), vitals.diasIbp(), vitals.temperature());
    }
}
