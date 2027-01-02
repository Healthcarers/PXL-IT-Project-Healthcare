package be.pxl.healthcareapi.vitals.domein.waveforms;

import be.pxl.healthcareapi.vitals.dto.TwelveLeadEcgResponse;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Thread-safe rolling 10-second (2500 samples @ 250 Hz) ring buffer storing the 8 independent
 * ECG leads (I, II, V1-V6) plus per-sample heart rate, deriving III, aVR, aVL and aVF on snapshot.
 */
public final class TwelveLeadRingBuffer {
    public static final int CAPACITY = TwelveLeadEcgGenerator.SAMPLE_COUNT;

    private final double[][] independent = new double[TwelveLeadEcgGenerator.INDEPENDENT_LEAD_COUNT][CAPACITY];
    private final double[] heartRates = new double[CAPACITY];
    private int writeIndex = 0;
    private int size = 0;

    public synchronized void record(double[] eightIndependentLeads, double heartRate) {
        for (int lead = 0; lead < TwelveLeadEcgGenerator.INDEPENDENT_LEAD_COUNT; lead++) {
            independent[lead][writeIndex] = eightIndependentLeads[lead];
        }
        heartRates[writeIndex] = Math.max(0.0, heartRate);
        writeIndex = (writeIndex + 1) % CAPACITY;
        if (size < CAPACITY) {
            size++;
        }
    }

    public synchronized boolean isEmpty() {
        return size == 0;
    }

    public synchronized int size() {
        return size;
    }

    public synchronized TwelveLeadEcgResponse snapshot(Instant capturedAt) {
        double[] i = new double[CAPACITY];
        double[] ii = new double[CAPACITY];
        double[] iii = new double[CAPACITY];
        double[] avr = new double[CAPACITY];
        double[] avl = new double[CAPACITY];
        double[] avf = new double[CAPACITY];
        double[] v1 = new double[CAPACITY];
        double[] v2 = new double[CAPACITY];
        double[] v3 = new double[CAPACITY];
        double[] v4 = new double[CAPACITY];
        double[] v5 = new double[CAPACITY];
        double[] v6 = new double[CAPACITY];

        double hrSum = 0.0;
        int startOffset = CAPACITY - size;
        for (int k = 0; k < size; k++) {
            int src = size < CAPACITY ? k : (writeIndex + k) % CAPACITY;
            int dst = startOffset + k;

            double valI = independent[0][src];
            double valII = independent[1][src];

            i[dst] = round3(valI);
            ii[dst] = round3(valII);
            iii[dst] = round3(valII - valI);
            avr[dst] = round3(-(valI + valII) / 2.0);
            avl[dst] = round3(valI - valII / 2.0);
            avf[dst] = round3(valII - valI / 2.0);

            v1[dst] = round3(independent[2][src]);
            v2[dst] = round3(independent[3][src]);
            v3[dst] = round3(independent[4][src]);
            v4[dst] = round3(independent[5][src]);
            v5[dst] = round3(independent[6][src]);
            v6[dst] = round3(independent[7][src]);

            hrSum += heartRates[src];
        }

        Map<String, double[]> leads = new LinkedHashMap<>();
        leads.put(EcgLead.I.code(), i);
        leads.put(EcgLead.II.code(), ii);
        leads.put(EcgLead.III.code(), iii);
        leads.put(EcgLead.AVR.code(), avr);
        leads.put(EcgLead.AVL.code(), avl);
        leads.put(EcgLead.AVF.code(), avf);
        leads.put(EcgLead.V1.code(), v1);
        leads.put(EcgLead.V2.code(), v2);
        leads.put(EcgLead.V3.code(), v3);
        leads.put(EcgLead.V4.code(), v4);
        leads.put(EcgLead.V5.code(), v5);
        leads.put(EcgLead.V6.code(), v6);

        double meanHr = size > 0 ? Math.round((hrSum / size) * 10.0) / 10.0 : 0.0;
        return new TwelveLeadEcgResponse(
                TwelveLeadEcgGenerator.SAMPLE_RATE,
                TwelveLeadEcgGenerator.DURATION_SECONDS,
                meanHr,
                capturedAt.toString(),
                leads
        );
    }

    private static double round3(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}
