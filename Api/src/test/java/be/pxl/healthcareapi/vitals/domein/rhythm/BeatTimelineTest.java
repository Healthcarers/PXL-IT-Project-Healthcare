package be.pxl.healthcareapi.vitals.domein.rhythm;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BeatTimelineTest {

    @Test
    void beatSpacingMatchesHeartRateWithoutJitter() {
        BeatTimeline t = new BeatTimeline(1, 0);
        t.extendTo(10_000, 60);

        for (int i = 1; i < t.beats().size(); i++) {
            double gap = t.beats().get(i).onsetMs() - t.beats().get(i - 1).onsetMs();
            assertThat(gap).isCloseTo(1000, within(1e-6));
        }
    }

    @Test
    void jitterStaysWithinTwoPercent() {
        BeatTimeline t = new BeatTimeline(2, 0.02);
        t.extendTo(60_000, 75);

        double rr = 60000.0 / 75;
        for (int i = 1; i < t.beats().size(); i++) {
            double gap = t.beats().get(i).onsetMs() - t.beats().get(i - 1).onsetMs();
            assertThat(gap).isBetween(rr * 0.98, rr * 1.02);
        }
    }

    @Test
    void pauseDoesNotCatchUpWhenHeartRateResumes() {
        BeatTimeline t = new BeatTimeline(3, 0);
        t.extendTo(5_000, 0);
        t.extendTo(6_000, 60);

        long beatsAfterPause = t.beats().stream().filter(b -> b.onsetMs() >= 5_000).count();
        assertThat(beatsAfterPause).isLessThanOrEqualTo(2);
    }

    @Test
    void startAtAvoidsBackfillingHistoricalBeats() {
        BeatTimeline t = new BeatTimeline(4, 0);
        t.startAt(60_000);
        t.extendTo(60_500, 60);

        assertThat(t.beats()).isNotEmpty();
        assertThat(t.beats().getFirst().onsetMs()).isEqualTo(60_000.0);
        assertThat(t.beats()).hasSizeLessThanOrEqualTo(2);
    }

    @Test
    void increasingHeartRateAfterVeryLowBpmResumesWithoutLongFlatline() {
        BeatTimeline t = new BeatTimeline(5, 0);
        t.extendTo(0, 1); // rr = 60_000 ms -> nextOnsetMs jumps to 60_000
        assertThat(t.beats()).hasSize(1);

        // Two seconds later, lecturer raises HR to 75 bpm (rr = 800 ms)
        t.extendTo(2_000, 75);
        t.extendTo(4_000, 75);

        var resumed = t.beats().stream().filter(b -> b.onsetMs() > 0).toList();
        assertThat(resumed).hasSizeGreaterThanOrEqualTo(3);
        assertThat(resumed.getFirst().onsetMs()).isCloseTo(2_000 + BeatTimeline.LOOKAHEAD_MS, within(1e-6));
        assertThat(resumed.get(1).onsetMs() - resumed.get(0).onsetMs()).isCloseTo(800.0, within(1e-6));
    }

    @Test
    void increasingHeartRateShortlyAfterBeatPullsNextOnsetBackToNewInterval() {
        BeatTimeline t = new BeatTimeline(6, 0);
        t.extendTo(0, 5); // rr = 12_000 ms -> nextOnsetMs jumps to 12_000

        t.extendTo(200, 75); // rr = 800 ms -> nextOnsetMs pulled back to 800
        t.extendTo(1_000, 75);

        assertThat(t.beats()).hasSizeGreaterThanOrEqualTo(2);
        assertThat(t.beats().get(1).onsetMs()).isCloseTo(800.0, within(1e-6));
    }

    @Test
    void asystoleClearsBeatsAndResumesCleanlyOnSinus() {
        BeatTimeline t = new BeatTimeline(7, 0);
        t.extendTo(1_000, 75, RhythmType.SINUS);
        assertThat(t.beats()).isNotEmpty();

        t.extendTo(1_200, 75, RhythmType.ASYSTOLE);
        assertThat(t.beats()).isEmpty();

        t.extendTo(2_000, 75, RhythmType.SINUS);
        assertThat(t.beats()).isNotEmpty();
        assertThat(t.beats().getFirst().onsetMs()).isGreaterThanOrEqualTo(1_200 + BeatTimeline.LOOKAHEAD_MS);
    }
}
