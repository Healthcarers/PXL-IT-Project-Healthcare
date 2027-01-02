package be.pxl.healthcareapi.vitals.services;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.domein.waveforms.EcgSource;
import be.pxl.healthcareapi.vitals.domein.waveforms.IbpSource;
import be.pxl.healthcareapi.vitals.domein.waveforms.Spo2Source;
import be.pxl.healthcareapi.vitals.domein.waveforms.WaveformSource;
import be.pxl.healthcareapi.vitals.dto.WaveformChunk;
import be.pxl.healthcareapi.vitals.repository.VitalsRepository;
import be.pxl.healthcareapi.room.services.RoomSimulationOperations;
import be.pxl.healthcareapi.room.services.RoomSimulationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class WaveformStreamServiceTest {
    private static final long ONE_SECOND_NS = 1_000_000_000L;

    @Mock VitalsRepository vitals;
    @Mock SimpMessagingTemplate messaging;
    @Mock
    RoomSimulationOperations simulations;
    @Captor ArgumentCaptor<Object> payloadCaptor;

    private final AtomicLong clock = new AtomicLong(0);

    record FakeSource(String channel, int sampleRate) implements WaveformSource {
        public String unit() { return "u"; }
        public double yMin() { return 0; }
        public double yMax() { return 1; }
        public double periodMs(VitalsSnapshot v) { return 1000; }
        public double valueAt(double cycleMs, VitalsSnapshot v) { return 0.5; }
    }

    @BeforeEach
    void setUp() {
        lenient()
                .when(vitals.current())
                .thenReturn(VitalsSnapshot.defaults());
    }

    private WaveformStreamService service(WaveformSource... sources) {
        return new WaveformStreamService(List.of(sources), vitals, messaging, simulations, clock::get);
    }

    @Test
    void publishesNothingBeforeAnySampleIsDue() {
        WaveformStreamService svc = service(new FakeSource("ecg", 250));

        svc.publishTick();

        verify(messaging, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    void oneSecondProducesExactlyTheSampleRateInSamples() {
        WaveformStreamService svc = service(new FakeSource("ecg", 250));

        clock.set(ONE_SECOND_NS);
        svc.publishTick();

        verify(messaging).convertAndSend(eq("/topic/waveform/ecg"), payloadCaptor.capture());
        WaveformChunk chunk = (WaveformChunk) payloadCaptor.getValue();
        assertThat(chunk.channel()).isEqualTo("ecg");
        assertThat(chunk.sampleRate()).isEqualTo(250);
        assertThat(chunk.startIndex()).isEqualTo(0);
        assertThat(chunk.samples()).hasSize(250);
    }

    @Test
    void consecutiveChunksAreContiguous() {
        WaveformStreamService svc = service(new FakeSource("ecg", 250));

        clock.set(ONE_SECOND_NS);
        svc.publishTick();
        clock.set(2 * ONE_SECOND_NS);
        svc.publishTick();

        verify(messaging, times(2))
                .convertAndSend(eq("/topic/waveform/ecg"), payloadCaptor.capture());

        List<Object> sent = payloadCaptor.getAllValues();
        WaveformChunk first = (WaveformChunk) sent.get(0);
        WaveformChunk second = (WaveformChunk) sent.get(1);
        assertThat(second.startIndex()).isEqualTo(first.startIndex() + first.samples().length);
    }

    @Test
    void rejectsDuplicateChannelNames() {
        assertThatThrownBy(() -> service(
                new FakeSource("ecg", 250),
                new FakeSource("ecg", 90)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void roomStreamsUseIndependentSnapshotsWithoutStartupBacklogAndDisappearOnClose() {
        var first = new VitalsSnapshot(125, 90, 22, 42, 1.3, 250, 140, 36.5);
        var second = VitalsSnapshot.defaults();
        var source = mock(WaveformSource.class);
        when(source.channel()).thenReturn("ibp");
        when(source.sampleRate()).thenReturn(125);
        when(source.periodMs(any())).thenReturn(1000.0);
        when(source.valueAt(anyDouble(), any())).thenAnswer(call -> ((VitalsSnapshot) call.getArgument(1)).sysIbp());
        var svc = service(source);
        when(simulations.streamingStates()).thenReturn(Map.of(
                "ABC123", new RoomSimulationService.StreamState(first, RhythmType.SINUS),
                "DEF456", new RoomSimulationService.StreamState(second, RhythmType.SINUS)));
        clock.set(60 * ONE_SECOND_NS);
        svc.publishTick();
        verify(messaging, never()).convertAndSend(eq("/topic/rooms/ABC123/waveform/ibp"), any(Object.class));

        clock.addAndGet(ONE_SECOND_NS);
        svc.publishTick();
        verify(messaging).convertAndSend(eq("/topic/rooms/ABC123/waveform/ibp"), payloadCaptor.capture());
        var chunk = (WaveformChunk) payloadCaptor.getValue();
        assertThat(chunk.startIndex()).isEqualTo(60 * 125);
        assertThat(chunk.samples()).hasSize(125).containsOnly(250);
        verify(source, atLeastOnce()).valueAt(anyDouble(), eq(first));
        verify(messaging).convertAndSend(eq("/topic/rooms/DEF456/waveform/ibp"), any(Object.class));

        clearInvocations(messaging);
        when(simulations.streamingStates()).thenReturn(Map.of(
                "DEF456", new RoomSimulationService.StreamState(second, RhythmType.SINUS)));
        clock.addAndGet(ONE_SECOND_NS);
        svc.publishTick();
        verify(messaging, never()).convertAndSend(eq("/topic/rooms/ABC123/waveform/ibp"), any(Object.class));
        verify(messaging).convertAndSend(eq("/topic/rooms/DEF456/waveform/ibp"), any(Object.class));
    }

    @Test
    void ecgStreamsExtendIndependentBeatTimelinesPerRoomAndProduceRPeaks() {
        var activeVitals = new VitalsSnapshot(75, 98, 15, 38, 1.0, 120, 80, 36.5);
        var flatlineVitals = new VitalsSnapshot(0, 98, 15, 38, 1.0, 120, 80, 36.5);
        var svc = service(new EcgSource());

        when(simulations.streamingStates()).thenReturn(Map.of(
                "ROOM1", new RoomSimulationService.StreamState(activeVitals, RhythmType.SINUS),
                "ROOM2", new RoomSimulationService.StreamState(flatlineVitals, RhythmType.SINUS)));

        // Start rooms late (at 60s) so their BeatTimelines initialize at 60_000 ms without backfill
        clock.set(60 * ONE_SECOND_NS);
        svc.publishTick();
        clearInvocations(messaging);

        clock.addAndGet(2 * ONE_SECOND_NS);
        svc.publishTick();

        var room1Captor = ArgumentCaptor.forClass(Object.class);
        var room2Captor = ArgumentCaptor.forClass(Object.class);
        var globalCaptor = ArgumentCaptor.forClass(Object.class);

        verify(messaging).convertAndSend(eq("/topic/rooms/ROOM1/waveform/ecg"), room1Captor.capture());
        verify(messaging).convertAndSend(eq("/topic/rooms/ROOM2/waveform/ecg"), room2Captor.capture());
        verify(messaging).convertAndSend(eq("/topic/waveform/ecg"), globalCaptor.capture());

        WaveformChunk room1 = (WaveformChunk) room1Captor.getValue();
        WaveformChunk room2 = (WaveformChunk) room2Captor.getValue();
        WaveformChunk global = (WaveformChunk) globalCaptor.getValue();

        assertThat(maxSample(room1.samples())).isGreaterThan(0.8);
        assertThat(maxSample(global.samples())).isGreaterThan(0.8);
        assertThat(room2.samples()).containsOnly(0.0);
    }

    @Test
    void ecgIbpAndSpo2ShareRoomBeatTimelineAndFlatlineTogether() {
        var activeVitals = new VitalsSnapshot(75, 98, 15, 38, 1.0, 120, 80, 36.5);
        var flatlineVitals = new VitalsSnapshot(0, 98, 15, 38, 1.0, 120, 80, 36.5);
        var svc = service(new EcgSource(), new IbpSource(), new Spo2Source());

        when(simulations.streamingStates()).thenReturn(Map.of(
                "ROOM1", new RoomSimulationService.StreamState(activeVitals, RhythmType.SINUS),
                "ROOM2", new RoomSimulationService.StreamState(flatlineVitals, RhythmType.SINUS)));

        clock.set(60 * ONE_SECOND_NS);
        svc.publishTick();
        clearInvocations(messaging);

        clock.addAndGet(2 * ONE_SECOND_NS);
        svc.publishTick();

        var ecgCaptor = ArgumentCaptor.forClass(Object.class);
        var ibpCaptor = ArgumentCaptor.forClass(Object.class);
        var spo2Captor = ArgumentCaptor.forClass(Object.class);
        var flatEcgCaptor = ArgumentCaptor.forClass(Object.class);
        var flatIbpCaptor = ArgumentCaptor.forClass(Object.class);
        var flatSpo2Captor = ArgumentCaptor.forClass(Object.class);

        verify(messaging).convertAndSend(eq("/topic/rooms/ROOM1/waveform/ecg"), ecgCaptor.capture());
        verify(messaging).convertAndSend(eq("/topic/rooms/ROOM1/waveform/ibp"), ibpCaptor.capture());
        verify(messaging).convertAndSend(eq("/topic/rooms/ROOM1/waveform/spo2"), spo2Captor.capture());
        verify(messaging).convertAndSend(eq("/topic/rooms/ROOM2/waveform/ecg"), flatEcgCaptor.capture());
        verify(messaging).convertAndSend(eq("/topic/rooms/ROOM2/waveform/ibp"), flatIbpCaptor.capture());
        verify(messaging).convertAndSend(eq("/topic/rooms/ROOM2/waveform/spo2"), flatSpo2Captor.capture());

        assertThat(maxSample(((WaveformChunk) ecgCaptor.getValue()).samples())).isGreaterThan(0.8);
        assertThat(maxSample(((WaveformChunk) ibpCaptor.getValue()).samples())).isGreaterThan(115.0);
        assertThat(maxSample(((WaveformChunk) spo2Captor.getValue()).samples())).isGreaterThan(0.8);
        assertThat(((WaveformChunk) flatEcgCaptor.getValue()).samples()).containsOnly(0.0);
        assertThat(((WaveformChunk) flatIbpCaptor.getValue()).samples()).containsOnly(0.0);
        assertThat(((WaveformChunk) flatSpo2Captor.getValue()).samples()).containsOnly(0.05);
    }

    @Test
    void recordsLiveTenSecondTwelveLeadWindowCapturingMidWindowRhythmChange() {
        var sinusVitals = new VitalsSnapshot(75, 98, 15, 38, 1.0, 120, 80, 36.5);
        var asystoleVitals = new VitalsSnapshot(0, 98, 15, 38, 1.0, 120, 80, 36.5);
        var svc = service(new EcgSource());

        // First 5 seconds: SINUS @ 75 bpm
        when(simulations.streamingStates()).thenReturn(Map.of(
                "ROOM1", new RoomSimulationService.StreamState(sinusVitals, RhythmType.SINUS)));
        for (int tick = 0; tick < 200; tick++) { // 200 * 25 ms = 5.0 s
            clock.addAndGet(25_000_000L);
            svc.publishTick();
        }

        // Next 5 seconds: switch to ASYSTOLE
        when(simulations.streamingStates()).thenReturn(Map.of(
                "ROOM1", new RoomSimulationService.StreamState(asystoleVitals, RhythmType.ASYSTOLE)));
        for (int tick = 0; tick < 200; tick++) { // 200 * 25 ms = 5.0 s
            clock.addAndGet(25_000_000L);
            svc.publishTick();
        }

        var snapshot = svc.snapshot("room1");
        assertThat(snapshot).isPresent();
        var ecg = snapshot.get();
        assertThat(ecg.leads().get("II")).hasSize(2500);
        assertThat(ecg.heartRate()).isBetween(35.0, 40.0);

        double[] leadII = ecg.leads().get("II");
        double firstHalfMax = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < 1250; i++) {
            firstHalfMax = Math.max(firstHalfMax, leadII[i]);
        }
        assertThat(firstHalfMax).isGreaterThan(0.8);

        for (int i = 1300; i < 2500; i++) {
            assertThat(leadII[i]).isZero();
        }
    }

    private static double maxSample(double[] samples) {
        double max = Double.NEGATIVE_INFINITY;
        for (double s : samples) {
            max = Math.max(max, s);
        }
        return max;
    }
}
