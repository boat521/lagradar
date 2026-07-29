package com.lagradar.stats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StatsStoreTest {

    private static final long MS = 1_000_000L;

    /** Feeds {@code seconds} seconds of ticks at a fixed MSPT. */
    private static void feed(StatsStore store, int seconds, double mspt) {
        long nanos = (long) (mspt * MS);
        for (int second = 0; second < seconds; second++) {
            for (int tick = 0; tick < 20; tick++) {
                store.recordTick(nanos);
            }
            store.rollSecond();
        }
    }

    @Test
    void meanAndTpsForHealthyServer() {
        StatsStore store = new StatsStore(900);
        feed(store, 60, 20.0);

        WindowStats w = store.window(60);
        assertEquals(20.0, w.meanMspt(), 0.5);
        assertEquals(20.0, w.tps(), 0.01, "MSPT under 50ms means the server keeps full tick rate");
        assertEquals(1200, w.tickCount());
    }

    @Test
    void tpsDegradesWhenMsptExceedsTheTickBudget() {
        StatsStore store = new StatsStore(900);
        feed(store, 60, 100.0);
        assertEquals(10.0, store.window(60).tps(), 0.2, "100ms per tick is 10 TPS");
    }

    @Test
    void percentilesTrackTheTail() {
        StatsStore store = new StatsStore(900);
        // 19 fast ticks and one slow tick per second, for ten seconds.
        for (int second = 0; second < 10; second++) {
            for (int tick = 0; tick < 19; tick++) {
                store.recordTick(10 * MS);
            }
            store.recordTick(200 * MS);
            store.rollSecond();
        }

        WindowStats w = store.window(10);
        assertTrue(w.p50() < 20.0, "median should stay near the fast ticks, got " + w.p50());
        assertTrue(w.p99() > 100.0, "p99 should reflect the 200ms outliers, got " + w.p99());
        assertEquals(200.0, w.maxMspt(), 5.0);
    }

    @Test
    void windowLongerThanHistoryUsesWhatExists() {
        StatsStore store = new StatsStore(900);
        feed(store, 5, 25.0);

        WindowStats w = store.window(900);
        assertEquals(5, w.seconds(), "only five seconds of data exist");
        assertEquals(25.0, w.meanMspt(), 0.5);
    }

    @Test
    void emptyStoreIsSafeToQuery() {
        // A status command run in the first second after startup must not throw.
        WindowStats w = new StatsStore(900).window(60);
        assertEquals(0, w.tickCount());
        assertEquals(0, w.seconds());
        assertEquals(20.0, w.tps(), 0.01, "no evidence of trouble reads as healthy");
    }

    @Test
    void spikeCountingUsesThreshold() {
        StatsStore store = new StatsStore(900);
        for (int second = 0; second < 10; second++) {
            for (int tick = 0; tick < 19; tick++) {
                store.recordTick(10 * MS);
            }
            store.recordTick(200 * MS);
            store.rollSecond();
        }

        assertEquals(10, store.spikeCount(10, 150 * MS), "one 200ms spike per second");
        assertEquals(0, store.spikeCount(10, 500 * MS), "nothing exceeds 500ms");
    }

    @Test
    void medianOverWindowResistsARecentShift() {
        StatsStore store = new StatsStore(900);
        feed(store, 300, 20.0);
        feed(store, 30, 90.0);

        assertEquals(20.0, store.medianMsptOver(330), 4.0,
                "the long median must resist a short spike, which is what makes SuddenChange work");
    }

    @Test
    void ringWrapsWithoutLeakingStaleSeconds() {
        StatsStore store = new StatsStore(10);
        feed(store, 10, 100.0);
        feed(store, 10, 20.0);

        assertEquals(20.0, store.window(10).meanMspt(), 0.5,
                "the overwritten seconds must not contribute after wrap");
        assertEquals(10, store.window(900).seconds(), "capacity bounds the history");
    }

    @Test
    void partialSecondIsNotCountedUntilRolled() {
        StatsStore store = new StatsStore(900);
        feed(store, 5, 20.0);
        store.recordTick(500 * MS);

        assertEquals(20.0, store.window(60).meanMspt(), 0.5,
                "an in-progress second must not skew the window until it completes");
    }

    @Test
    void maxTracksTheWorstSingleTick() {
        StatsStore store = new StatsStore(900);
        feed(store, 5, 20.0);
        store.recordTick(742 * MS);
        store.rollSecond();

        assertEquals(742.0, store.window(60).maxMspt(), 12.0);
    }
}
