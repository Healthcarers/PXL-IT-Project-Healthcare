package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;

public interface WaveformSource {
    String channel();
    int sampleRate();
    String unit();
    double yMin();
    double yMax();

    double periodMs(VitalsSnapshot vitals);

    double valueAt(double cycleMs, VitalsSnapshot vitals);
}
