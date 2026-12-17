package be.pxl.healthcareapi.vitals.services;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.dto.WaveformChunk;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
final class WaveformPublisher {
    private static final int MAX_BATCH = 1000;
    private final SimpMessagingTemplate messaging;

    WaveformPublisher(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    void publish(List<WaveformStream> streams, VitalsSnapshot vitals, RhythmType rhythm,
                 BeatTimeline beats, double elapsedSec, String topic) {
        publish(streams, vitals, rhythm, PacingState.OFF, false, beats, elapsedSec, topic);
    }

    void publish(List<WaveformStream> streams, VitalsSnapshot vitals, RhythmType rhythm,
                 PacingState pacing, boolean pacedBeats,
                 BeatTimeline beats, double elapsedSec, String topic) {
        PacingState effectivePacing = pacing == null ? PacingState.OFF : pacing;
        for (WaveformStream stream : streams) {
            long due = (long) (elapsedSec * stream.source().sampleRate()) - stream.nextIndex();
            int count = (int) Math.min(due, MAX_BATCH);
            if (count <= 0) continue;

            long start = stream.nextIndex();
            double[] samples = new double[count];
            for (int i = 0; i < count; i++) {
                samples[i] = stream.nextSample(vitals, rhythm, beats, effectivePacing, pacedBeats);
            }
            messaging.convertAndSend(topic + stream.source().channel(),
                    new WaveformChunk(stream.source().channel(), start, stream.source().sampleRate(), samples));
        }
    }
}
