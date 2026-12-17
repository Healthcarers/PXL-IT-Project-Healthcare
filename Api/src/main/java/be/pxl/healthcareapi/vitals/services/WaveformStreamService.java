package be.pxl.healthcareapi.vitals.services;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.domein.waveforms.WaveformSource;
import be.pxl.healthcareapi.vitals.repository.VitalsRepository;
import be.pxl.healthcareapi.room.services.RoomSimulationOperations;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

@Service
public class WaveformStreamService {
    static final int TICK_MS = 25;
    private final VitalsRepository vitalsRepository;
    private final WaveformPublisher publisher;
    private final List<WaveformStream> streams;
    private final LongSupplier nanoClock;
    private final long startNanos;
    private record RoomStream(List<WaveformStream> channels, BeatTimeline beats) {}

    private final RoomSimulationOperations simulations;
    private final Map<String, RoomStream> roomStreams = new HashMap<>();
    private final BeatTimeline globalBeats = new BeatTimeline(42L);

    @Autowired
    public WaveformStreamService(List<WaveformSource> sources,
                                 VitalsRepository vitalsRepository,
                                 SimpMessagingTemplate messaging, RoomSimulationOperations simulations) {
        this(sources, vitalsRepository, new WaveformPublisher(messaging), simulations, System::nanoTime);
    }

    public WaveformStreamService(List<WaveformSource> sources,
                                 VitalsRepository vitalsRepository,
                                 SimpMessagingTemplate messaging,
                                 RoomSimulationOperations simulations,
                                 LongSupplier nanoClock) {
        this(sources, vitalsRepository, new WaveformPublisher(messaging), simulations, nanoClock);
    }

    WaveformStreamService(List<WaveformSource> sources, VitalsRepository vitalsRepository,
                          WaveformPublisher publisher, RoomSimulationOperations simulations,
                          LongSupplier nanoClock) {
        this.vitalsRepository = vitalsRepository;
        this.publisher = publisher;
        this.simulations = simulations;
        this.nanoClock = nanoClock;
        this.startNanos = nanoClock.getAsLong();

        Set<String> seen = new HashSet<>();
        for (WaveformSource source : sources) {
            if (!seen.add(source.channel())) {
                throw new  IllegalArgumentException("Channel " + source.channel() + " is already in use");
            }
        }
        this.streams = sources.stream().map(WaveformStream::new).toList();
    }

    @Scheduled(fixedRate = TICK_MS)
    public void publishTick() {
        VitalsSnapshot globalIntrinsic = vitalsRepository.current();
        PacingState globalPacing = vitalsRepository.pacing() != null ? vitalsRepository.pacing() : PacingState.OFF;
        boolean globalCaptured = globalPacing.hasCapture(globalIntrinsic.heartRate());
        VitalsSnapshot globalVitals = globalCaptured
                ? globalIntrinsic.withHeartRate(globalPacing.ratePpm())
                : globalIntrinsic;
        double elapsedSec = (nanoClock.getAsLong() - startNanos) / 1e9;
        publisher.publish(streams, globalVitals, RhythmType.SINUS, globalPacing, globalCaptured,
                globalBeats, elapsedSec, "/topic/waveform/");

        var roomStates = simulations.streamingStates();
        roomStreams.keySet().retainAll(roomStates.keySet());
        roomStates.forEach((code, state) -> {
            RoomStream roomStream = roomStreams.computeIfAbsent(code, ignored -> {
                List<WaveformStream> channels = streams.stream().map(stream -> {
                    var channel = new WaveformStream(stream.source());
                    channel.startAt((long) (elapsedSec * stream.source().sampleRate()));
                    return channel;
                }).toList();
                BeatTimeline roomBeats = new BeatTimeline(42L);
                roomBeats.startAt(elapsedSec * 1000.0);
                return new RoomStream(channels, roomBeats);
            });
            publisher.publish(roomStream.channels(), state.vitals(), state.rhythm(),
                    state.pacing(), state.pacedCapture(), roomStream.beats(),
                    elapsedSec, "/topic/rooms/" + code + "/waveform/");
        });
    }

    public List<WaveformSource> channels() {
        return streams.stream().map(WaveformStream::source).toList();
    }
}
