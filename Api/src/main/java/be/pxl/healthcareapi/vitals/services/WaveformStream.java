package be.pxl.healthcareapi.vitals.services;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.domein.waveforms.BeatDrivenSource;
import be.pxl.healthcareapi.vitals.domein.waveforms.WaveformSource;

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

    double nextSample(VitalsSnapshot vitals, RhythmType rhythm, BeatTimeline beats) {
        double raw;
        if (source instanceof BeatDrivenSource driven) {
            double tMs = nextIndex * 1000.0 / source.sampleRate();
            beats.extendTo(tMs, vitals.heartRate(), rhythm);
            raw = driven.valueAt(tMs, vitals, rhythm, beats);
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
