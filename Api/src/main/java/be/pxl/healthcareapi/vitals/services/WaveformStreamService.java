package be.pxl.healthcareapi.vitals.services;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.domein.waveforms.TwelveLeadEcgGenerator;
import be.pxl.healthcareapi.vitals.domein.waveforms.TwelveLeadRingBuffer;
import be.pxl.healthcareapi.vitals.domein.waveforms.WaveformSource;
import be.pxl.healthcareapi.vitals.dto.TwelveLeadEcgResponse;
import be.pxl.healthcareapi.vitals.repository.VitalsRepository;
import be.pxl.healthcareapi.room.services.RoomSimulationOperations;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

@Service
public class WaveformStreamService implements TwelveLeadRecorder {
    static final int TICK_MS = 25;
    private final VitalsRepository vitalsRepository;
    private final WaveformPublisher publisher;
    private final TwelveLeadEcgGenerator twelveLeadEcgGenerator;
    private final List<WaveformStream> streams;
    private final LongSupplier nanoClock;
    private final long startNanos;
    private record RoomStream(List<WaveformStream> channels, BeatTimeline beats, TwelveLeadRingBuffer twelveLeadBuffer) {}

    private final RoomSimulationOperations simulations;
    private final Map<String, RoomStream> roomStreams = new ConcurrentHashMap<>();
    private final BeatTimeline globalBeats = new BeatTimeline(42L);

    @Autowired
    public WaveformStreamService(List<WaveformSource> sources,
                                 VitalsRepository vitalsRepository,
                                 SimpMessagingTemplate messaging,
                                 RoomSimulationOperations simulations,
                                 TwelveLeadEcgGenerator twelveLeadEcgGenerator) {
        this(sources, vitalsRepository, new WaveformPublisher(messaging), simulations,
                twelveLeadEcgGenerator, System::nanoTime);
    }

    public WaveformStreamService(List<WaveformSource> sources,
                                 VitalsRepository vitalsRepository,
                                 SimpMessagingTemplate messaging,
                                 RoomSimulationOperations simulations,
                                 LongSupplier nanoClock) {
        this(sources, vitalsRepository, new WaveformPublisher(messaging), simulations,
                new TwelveLeadEcgGenerator(), nanoClock);
    }

    WaveformStreamService(List<WaveformSource> sources, VitalsRepository vitalsRepository,
                          WaveformPublisher publisher, RoomSimulationOperations simulations,
                          TwelveLeadEcgGenerator twelveLeadEcgGenerator,
                          LongSupplier nanoClock) {
        this.vitalsRepository = vitalsRepository;
        this.publisher = publisher;
        this.simulations = simulations;
        this.twelveLeadEcgGenerator = twelveLeadEcgGenerator;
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
        VitalsSnapshot vitals = vitalsRepository.current();
        double elapsedSec = (nanoClock.getAsLong() - startNanos) / 1e9;
        publisher.publish(streams, vitals, RhythmType.SINUS, globalBeats, elapsedSec, "/topic/waveform/");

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
                return new RoomStream(channels, roomBeats, new TwelveLeadRingBuffer());
            });
            WaveformStream ecgStream = findEcgStream(roomStream.channels());
            long ecgStart = ecgStream != null ? ecgStream.nextIndex() : 0L;

            publisher.publish(roomStream.channels(), state.vitals(), state.rhythm(), roomStream.beats(),
                    elapsedSec, "/topic/rooms/" + code + "/waveform/");

            if (ecgStream != null) {
                long ecgEnd = ecgStream.nextIndex();
                if (ecgEnd > ecgStart) {
                    recordTwelveLeadSamples(roomStream, ecgStream, ecgStart, ecgEnd, state.vitals(), state.rhythm());
                }
            }
        });
    }

    @Override
    public Optional<TwelveLeadEcgResponse> snapshot(String roomCode) {
        if (roomCode == null) {
            return Optional.empty();
        }
        RoomStream roomStream = roomStreams.get(roomCode);
        if (roomStream == null) {
            roomStream = roomStreams.get(roomCode.toUpperCase());
        }
        if (roomStream == null || roomStream.twelveLeadBuffer().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(roomStream.twelveLeadBuffer().snapshot(Instant.now()));
    }

    private void recordTwelveLeadSamples(RoomStream roomStream,
                                         WaveformStream ecgStream,
                                         long startIndex,
                                         long endIndex,
                                         VitalsSnapshot vitals,
                                         RhythmType rhythm) {
        int sampleRate = ecgStream.source().sampleRate();
        double effectiveHr = rhythm == RhythmType.ASYSTOLE ? 0.0 : Math.max(0.0, vitals.heartRate());
        double[] sampleBuf = new double[TwelveLeadEcgGenerator.INDEPENDENT_LEAD_COUNT];

        for (long idx = startIndex; idx < endIndex; idx++) {
            double tMs = idx * 1000.0 / sampleRate;
            twelveLeadEcgGenerator.sampleIndependentLeads(tMs, vitals, rhythm, roomStream.beats(), sampleBuf);
            roomStream.twelveLeadBuffer().record(sampleBuf, effectiveHr);
        }
    }

    private static WaveformStream findEcgStream(List<WaveformStream> channels) {
        for (WaveformStream stream : channels) {
            if ("ecg".equals(stream.source().channel())) {
                return stream;
            }
        }
        return null;
    }

    public List<WaveformSource> channels() {
        return streams.stream().map(WaveformStream::source).toList();
    }
}
