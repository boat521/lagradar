package com.lagradar.detect;

import com.lagradar.config.LagRadarConfig;
import com.lagradar.stats.Baseline;
import com.lagradar.stats.HealthRing;
import com.lagradar.stats.HealthSample;
import com.lagradar.stats.StatsStore;
import java.util.List;

/** Builders for detector inputs, so each test reads as the situation it describes. */
final class Fixtures {

    static final long MS = 1_000_000L;

    /** Past the startup warm-up, so detectors are not suppressed as world generation. */
    static final long SETTLED_UPTIME = 600_000L;

    private Fixtures() {
    }

    static LagRadarConfig defaults() {
        return LagRadarConfig.defaults();
    }

    /** A store holding {@code seconds} of steady ticks at {@code mspt}. */
    static StatsStore steady(double mspt, int seconds) {
        StatsStore store = new StatsStore(900);
        feed(store, mspt, seconds);
        return store;
    }

    static void feed(StatsStore store, double mspt, int seconds) {
        long nanos = (long) (mspt * MS);
        for (int second = 0; second < seconds; second++) {
            for (int tick = 0; tick < 20; tick++) {
                store.recordTick(nanos);
            }
            store.rollSecond();
        }
    }

    /** Adds one second containing a single spike among otherwise healthy ticks. */
    static void feedSpike(StatsStore store, double spikeMillis) {
        for (int tick = 0; tick < 19; tick++) {
            store.recordTick(10 * MS);
        }
        store.recordTick((long) (spikeMillis * MS));
        store.rollSecond();
    }

    /** Spreads {@code count} spikes across {@code windowSeconds} of otherwise healthy ticks. */
    static void feedSpikes(StatsStore store, int count, double spikeMillis, int windowSeconds) {
        for (int second = 0; second < windowSeconds; second++) {
            if (second < count) {
                feedSpike(store, spikeMillis);
            } else {
                feed(store, 10.0, 1);
            }
        }
    }

    static Baseline baselineAt(double mspt) {
        Baseline baseline = new Baseline();
        for (int i = 0; i < 900; i++) {
            baseline.observe(mspt);
        }
        return baseline;
    }

    static Baseline unestablishedBaseline() {
        return new Baseline();
    }

    /** A health ring showing a steady heap and GC profile across {@code seconds}. */
    static HealthRing health(double heapFraction, double gcFraction, int seconds) {
        HealthRing ring = new HealthRing(900);
        long heapMax = 8_000_000_000L;
        long gcMillis = 0L;
        for (int second = 0; second <= seconds; second++) {
            ring.add(new HealthSample(
                    second * 1000L,
                    10,
                    (long) (heapMax * heapFraction),
                    heapMax,
                    second,
                    gcMillis,
                    5000,
                    3,
                    1500,
                    400));
            gcMillis += (long) (1000 * gcFraction);
        }
        return ring;
    }

    static HealthRing healthyMemory() {
        return health(0.45, 0.02, 120);
    }

    static DetectorContext context(StatsStore stats, HealthRing health, Baseline baseline, long nowMillis) {
        return new DetectorContext(stats, health, baseline, defaults(), nowMillis,
                SETTLED_UPTIME, List.of());
    }

    static DetectorContext context(StatsStore stats, long nowMillis) {
        return context(stats, healthyMemory(), unestablishedBaseline(), nowMillis);
    }
}
