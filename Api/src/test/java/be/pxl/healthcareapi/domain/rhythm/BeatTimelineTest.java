package be.pxl.healthcareapi.domain.rhythm;

import be.pxl.healthcareapi.domein.rhythm.BeatTimeline;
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
}
