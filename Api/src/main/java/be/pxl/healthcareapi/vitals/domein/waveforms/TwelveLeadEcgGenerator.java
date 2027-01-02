package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.Beat;
import be.pxl.healthcareapi.vitals.domein.rhythm.BeatTimeline;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.dto.TwelveLeadEcgResponse;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Component
public class TwelveLeadEcgGenerator {
    public static final int SAMPLE_RATE = 250;
    public static final double DURATION_SECONDS = 10.0;
    public static final int SAMPLE_COUNT = (int) (SAMPLE_RATE * DURATION_SECONDS);
    public static final int INDEPENDENT_LEAD_COUNT = 8;

    private static final double FIRST_BEAT_ONSET_MS = 150.0;
    private static final double PRE_ONSET_MS = 150.0;
    private static final double POST_ONSET_MS = 900.0;
    private static final double MAX_TIME_SCALE = EcgSource.MAX_TIME_SCALE;

    private static final EcgLead[] INDEPENDENT_LEADS = {
            EcgLead.I, EcgLead.II, EcgLead.V1, EcgLead.V2, EcgLead.V3, EcgLead.V4, EcgLead.V5, EcgLead.V6
    };

    private record LeadMorphology(
            double pAmp,
            double pLateAmp,
            double qAmp,
            double rAmp,
            double sAmp,
            double tAmp
    ) {}

    private static final Map<EcgLead, LeadMorphology> SINUS_PROFILES = Map.of(
            EcgLead.I,  new LeadMorphology(0.06,  0.00, -0.02, 0.32, -0.08, 0.10),
            EcgLead.II, new LeadMorphology(0.15,  0.00, -0.15, 1.00, -0.25, 0.30),
            EcgLead.V1, new LeadMorphology(0.05, -0.04,  0.00, 0.35, -0.95, 0.06),
            EcgLead.V2, new LeadMorphology(0.07,  0.00,  0.00, 0.55, -1.10, 0.20),
            EcgLead.V3, new LeadMorphology(0.09,  0.00,  0.00, 0.85, -0.90, 0.32),
            EcgLead.V4, new LeadMorphology(0.10,  0.00, -0.05, 1.55, -0.45, 0.38),
            EcgLead.V5, new LeadMorphology(0.10,  0.00, -0.08, 1.45, -0.25, 0.35),
            EcgLead.V6, new LeadMorphology(0.08,  0.00, -0.06, 0.95, -0.12, 0.25)
    );

    public void sampleIndependentLeads(double tMs,
                                       VitalsSnapshot vitals,
                                       RhythmType rhythm,
                                       BeatTimeline beats,
                                       double[] outEightLeads) {
        RhythmType effectiveRhythm = rhythm == null ? RhythmType.SINUS : rhythm;
        if (effectiveRhythm == RhythmType.ASYSTOLE || vitals.heartRate() <= 0.0) {
            Arrays.fill(outEightLeads, 0, INDEPENDENT_LEAD_COUNT, 0.0);
            return;
        }

        Map<EcgLead, LeadMorphology> profiles = profilesFor(effectiveRhythm);
        List<Beat> beatList = beats.beats();
        double scale = vitals.ampScale();

        for (int idx = 0; idx < INDEPENDENT_LEAD_COUNT; idx++) {
            outEightLeads[idx] = sampleLead(tMs, beatList, profiles.get(INDEPENDENT_LEADS[idx])) * scale;
        }
    }

    public TwelveLeadEcgResponse generate(VitalsSnapshot vitals, RhythmType rhythm) {
        return generate(vitals, rhythm, ThreadLocalRandom.current().nextLong(), Instant.now());
    }

    public TwelveLeadEcgResponse generate(VitalsSnapshot vitals, RhythmType rhythm, long seed, Instant capturedAt) {
        RhythmType effectiveRhythm = rhythm == null ? RhythmType.SINUS : rhythm;
        double effectiveHr = effectiveRhythm == RhythmType.ASYSTOLE ? 0.0 : Math.max(0.0, vitals.heartRate());
        double durationMs = DURATION_SECONDS * 1000.0;

        BeatTimeline timeline = new BeatTimeline(seed);
        if (effectiveHr > 0.0) {
            timeline.startAt(FIRST_BEAT_ONSET_MS);
            timeline.extendTo(durationMs, effectiveHr, effectiveRhythm);
        }

        TwelveLeadRingBuffer buffer = new TwelveLeadRingBuffer();
        double[] sample = new double[INDEPENDENT_LEAD_COUNT];
        for (int i = 0; i < SAMPLE_COUNT; i++) {
            double tMs = i * 1000.0 / SAMPLE_RATE;
            sampleIndependentLeads(tMs, vitals, effectiveRhythm, timeline, sample);
            buffer.record(sample, effectiveHr);
        }

        return buffer.snapshot(capturedAt);
    }

    private static Map<EcgLead, LeadMorphology> profilesFor(RhythmType rhythm) {
        return switch (rhythm) {
            case SINUS, ASYSTOLE -> SINUS_PROFILES;
        };
    }

    private static double sampleLead(double tMs, List<Beat> beats, LeadMorphology m) {
        double sum = 0.0;
        for (Beat beat : beats) {
            double dt = tMs - beat.onsetMs();
            if (dt > -PRE_ONSET_MS && dt < POST_ONSET_MS) {
                sum += sinusBeat(dt, beat.rrMs(), m);
            }
        }
        return sum;
    }

    private static double sinusBeat(double dt, double rrMs, LeadMorphology m) {
        double k = Math.min(Math.sqrt(rrMs / 1000.0), MAX_TIME_SCALE);
        double r = 160.0 * k;

        double p = gaussian(dt, 0.0, Math.max(12.0, 25.0 * k), m.pAmp());
        if (m.pLateAmp() != 0.0) {
            p += gaussian(dt, 22.0 * k, Math.max(10.0, 16.0 * k), m.pLateAmp());
        }
        double q = m.qAmp() == 0.0 ? 0.0 : gaussian(dt, r - 20.0, 8.0, m.qAmp());
        double rPeak = gaussian(dt, r, 10.0, m.rAmp());
        double s = m.sAmp() == 0.0 ? 0.0 : gaussian(dt, r + 20.0, 8.0, m.sAmp());
        double t = gaussian(dt, r + 180.0 * k, Math.max(15.0, 45.0 * k), m.tAmp());

        return p + q + rPeak + s + t;
    }

    private static double gaussian(double t, double center, double sigma, double amp) {
        double d = t - center;
        return amp * Math.exp(-(d * d) / (2.0 * sigma * sigma));
    }
}
