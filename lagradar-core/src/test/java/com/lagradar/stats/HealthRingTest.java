package com.lagradar.stats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HealthRingTest {

    private static HealthSample sample(long epochMillis, long gcCount, long gcMillis, int chunks) {
        return new HealthSample(epochMillis, 10, 2_000_000_000L, 8_000_000_000L,
                gcCount, gcMillis, chunks, 3, 1500, 400);
    }

    @Test
    void gcFractionUsesDeltasNotLifetimeTotals() {
        // JMX reports cumulative GC time since JVM start. Using it directly would
        // report a meaningless lifetime average and never detect a new problem.
        HealthRing ring = new HealthRing(900);
        ring.add(sample(0L, 1000, 500_000, 5000));
        ring.add(sample(10_000L, 1010, 502_000, 5000));

        assertEquals(0.20, ring.gcTimeFraction(10), 0.01,
                "two seconds of GC inside a ten-second window is 20%");
    }

    @Test
    void heapFraction() {
        HealthRing ring = new HealthRing(900);
        ring.add(sample(0L, 0, 0, 5000));
        assertEquals(0.25, ring.heapUsedFraction(), 0.001);
    }

    @Test
    void chunkChurnMeasuresMovementNotNetChange() {
        // Players exploring load and unload chunks constantly; the net change can
        // be zero while the churn is severe.
        HealthRing ring = new HealthRing(900);
        ring.add(sample(0L, 0, 0, 5000));
        ring.add(sample(1000L, 0, 0, 5300));
        ring.add(sample(2000L, 0, 0, 5000));

        assertEquals(300.0, ring.chunkChurnPerSecond(2), 1.0);
    }

    @Test
    void emptyRingIsSafeToQuery() {
        // A status command in the first second after startup must not throw.
        HealthRing ring = new HealthRing(900);
        assertNull(ring.latest());
        assertEquals(0.0, ring.gcTimeFraction(60), 0.001);
        assertEquals(0.0, ring.heapUsedFraction(), 0.001);
        assertEquals(0.0, ring.chunkChurnPerSecond(60), 0.001);
        assertTrue(ring.lastSeconds(60).isEmpty());
    }

    @Test
    void singleSampleIsSafeToQuery() {
        HealthRing ring = new HealthRing(900);
        ring.add(sample(0L, 5, 100, 5000));
        assertEquals(0.0, ring.gcTimeFraction(60), 0.001, "one sample yields no delta");
        assertEquals(0.25, ring.heapUsedFraction(), 0.001);
    }

    @Test
    void wrapsWithoutRetainingStaleSamples() {
        HealthRing ring = new HealthRing(4);
        for (int i = 0; i < 10; i++) {
            ring.add(sample(i * 1000L, 0, 0, 5000 + i));
        }
        assertEquals(4, ring.lastSeconds(900).size());
        assertEquals(5009, ring.latest().loadedChunks());
    }

    @Test
    void gcFractionIsClampedToSomethingSane() {
        // A JVM that reports more GC time than wall time (multiple parallel GC
        // threads each accruing time) must not produce a fraction above 1.
        HealthRing ring = new HealthRing(900);
        ring.add(sample(0L, 0, 0, 5000));
        ring.add(sample(1000L, 10, 8_000, 5000));
        assertTrue(ring.gcTimeFraction(10) <= 1.0, "got " + ring.gcTimeFraction(10));
    }

    @Test
    void playerDeltaDetectsAnInflux() {
        HealthRing ring = new HealthRing(900);
        ring.add(new HealthSample(0L, 10, 1L, 8L, 0, 0, 5000, 3, 1500, 400));
        ring.add(new HealthSample(60_000L, 60, 1L, 8L, 0, 0, 5000, 3, 1500, 400));
        assertEquals(50, ring.playerDelta(60));
    }
}
