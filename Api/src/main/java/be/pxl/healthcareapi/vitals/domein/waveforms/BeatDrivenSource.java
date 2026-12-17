package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;

public interface BeatDrivenSource extends WaveformSource {
    double valueAt(double tMs, VitalsSnapshot v, RhythmType rhythm, BeatTimeline beats);

    @Override
    default double valueAt(double cycleMs, VitalsSnapshot v) {
        throw new UnsupportedOperationException(channel() + " needs a beat timeline");
    }
}
