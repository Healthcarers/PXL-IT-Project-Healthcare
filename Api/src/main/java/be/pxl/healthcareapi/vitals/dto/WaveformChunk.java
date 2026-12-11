package be.pxl.healthcareapi.vitals.dto;

public record WaveformChunk(String channel, long startIndex, int sampleRate, double[] samples) {}
