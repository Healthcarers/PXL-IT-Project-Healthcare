package be.pxl.healthcareapi.vitals.dto;

public record VitalsUpdateRequest(Double heartRate, Double spo2, Double respRate, Double etco2, Double ampScale,
                                  Double sysIbp, Double diasIbp, Double temperature) {}
