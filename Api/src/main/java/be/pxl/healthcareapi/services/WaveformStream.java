package be.pxl.healthcareapi.services;

import be.pxl.healthcareapi.domein.VitalsSnapshot;
import be.pxl.healthcareapi.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.domein.waveforms.BeatDrivenSource;
import be.pxl.healthcareapi.domein.waveforms.WaveformSource;

final class WaveformStream {
    private final WaveformSource source;
    private long nextIndex;
    private double cycleMs;

    WaveformStream(WaveformSource source) {
        this.source = source;
    }

    WaveformSource source() { return source; }
    long nextIndex() { return nextIndex; }

    void startAt(long index) { nextIndex = index; }

    double nextSample(VitalsSnapshot vitals, BeatTimeline beats) {
        double raw;
        if (source instanceof BeatDrivenSource driven) {
            double tMs = nextIndex * 1000.0 / source.sampleRate();
            raw = driven.valueAt(tMs, vitals, beats);
        } else {
            double period = source.periodMs(vitals);
            cycleMs %= period;
            raw = source.valueAt(cycleMs, vitals);
            cycleMs += 1000.0 / source.sampleRate();
        }
        nextIndex++;
        return Math.round(raw * 1000) / 1000.0;
    }
}
