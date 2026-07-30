/*
 * Copyright 2026 the Lag Radar authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.lagradar.stats;

/**
 * Rolling tick statistics: the foundation every detector reads from.
 *
 * <p>Two levels of storage, both fixed-size and allocated once:
 *
 * <ul>
 *   <li>a {@link TickRing} of raw durations covering roughly the last minute, for
 *       spike detail;
 *   <li>a ring of {@link SecondBucket}s covering fifteen minutes, for window queries.
 * </ul>
 *
 * <p>Raw ticks are never rescanned to answer a window query. Folding at most 900
 * buckets is cheap and, crucially, independent of tick rate, so the cost of a
 * {@code /lagradar perf} does not rise when the server is already struggling.
 *
 * <p>Total footprint is under 100 KB and does not grow with uptime.
 *
 * <p><b>Threading:</b> {@link #recordTick} and {@link #rollSecond} are called from the
 * server thread only. Window queries may run from the analysis thread; they read a
 * consistent-enough snapshot for diagnostic purposes and never mutate.
 */
public final class StatsStore {

    /** Raw ring capacity: a power of two holding at least 60 s at 20 TPS. */
    private static final int RAW_CAPACITY = 2048;

    private final SecondBucket[] buckets;
    private final TickRing rawTicks = new TickRing(RAW_CAPACITY);

    /** Index of the second currently being accumulated. */
    private int cursor;

    /** Number of completed seconds retained, capped at capacity. */
    private int filled;

    public StatsStore(int seconds) {
        if (seconds <= 0) {
            throw new IllegalArgumentException("seconds must be positive, got " + seconds);
        }
        this.buckets = new SecondBucket[seconds];
        for (int i = 0; i < seconds; i++) {
            this.buckets[i] = new SecondBucket();
        }
    }

    /** Hot path: called once per tick from the server thread. Allocation-free. */
    public void recordTick(long nanos) {
        rawTicks.record(nanos);
        buckets[cursor].record(nanos);
    }

    /**
     * Closes the current second and begins the next.
     *
     * <p>Called once per second from the server thread. The bucket about to be
     * overwritten is reset rather than reallocated.
     */
    public void rollSecond() {
        if (filled < buckets.length) {
            filled++;
        }
        cursor = (cursor + 1) % buckets.length;
        buckets[cursor].reset();
    }

    public TickRing rawTicks() {
        return rawTicks;
    }

    public int retainedSeconds() {
        return filled;
    }

    /**
     * Statistics over the most recent completed seconds.
     *
     * <p>The in-progress second is excluded, so a partially-filled second cannot skew
     * a window. The returned {@code seconds} reflects what was actually available.
     */
    public WindowStats window(int seconds) {
        int span = Math.min(seconds, filled);
        if (span <= 0) {
            return WindowStats.empty();
        }

        int[] merged = new int[MsptHistogram.BUCKETS];
        long totalTicks = 0L;
        long totalNanos = 0L;
        long maxNanos = 0L;

        for (int back = 1; back <= span; back++) {
            SecondBucket bucket = bucketBack(back);
            bucket.mergeInto(merged);
            totalTicks += bucket.tickCount();
            totalNanos += bucket.sumNanos();
            maxNanos = Math.max(maxNanos, bucket.maxNanos());
        }

        if (totalTicks == 0L) {
            return new WindowStats(span, 0, 0.0, 0.0, 0.0, 0.0, 0.0, WindowStats.TARGET_TPS, 0);
        }

        double meanMspt = totalNanos / (double) totalTicks / 1_000_000.0;
        return new WindowStats(
                span,
                (int) totalTicks,
                meanMspt,
                MsptHistogram.percentile(merged, totalTicks, 0.50),
                MsptHistogram.percentile(merged, totalTicks, 0.95),
                MsptHistogram.percentile(merged, totalTicks, 0.99),
                maxNanos / 1_000_000.0,
                WindowStats.tpsFromMspt(meanMspt),
                countAtOrAbove(merged, WindowStats.BADLY_OVERRUN_MS));
    }

    /** Ticks in the merged histogram at or above {@code thresholdMs}. */
    private static int countAtOrAbove(int[] merged, double thresholdMs) {
        int total = 0;
        for (int i = 0; i < MsptHistogram.BUCKETS; i++) {
            if (MsptHistogram.lowerBoundMs(i) >= thresholdMs) {
                total += merged[i];
            }
        }
        return total;
    }

    /**
     * Median MSPT over a long window, used as the stable reference that
     * {@code SuddenChange} compares the recent minute against.
     */
    public double medianMsptOver(int seconds) {
        return window(seconds).p50();
    }

    /**
     * Counts ticks at or above {@code thresholdNanos} in the window.
     *
     * <p>Resolution is bucket-level. The count is exact when the threshold falls on a
     * histogram bucket edge, which the shipped defaults (150 ms, 100 ms, 220 ms) do by
     * design; an arbitrary threshold may under-count within the straddling bucket.
     */
    public int spikeCount(int seconds, long thresholdNanos) {
        int span = Math.min(seconds, filled);
        int total = 0;
        for (int back = 1; back <= span; back++) {
            total += bucketBack(back).countAtOrAbove(thresholdNanos);
        }
        return total;
    }

    /** Mean MSPT per second over the window, oldest first, for sparkline rendering. */
    public double[] recentMsptPerSecond(int seconds) {
        int span = Math.min(seconds, filled);
        double[] out = new double[span];
        for (int i = 0; i < span; i++) {
            SecondBucket bucket = bucketBack(span - i);
            out[i] = bucket.isEmpty() ? 0.0 : bucket.sumNanos() / (double) bucket.tickCount() / 1_000_000.0;
        }
        return out;
    }

    /** @param back 1 is the most recently completed second */
    private SecondBucket bucketBack(int back) {
        int index = Math.floorMod(cursor - back, buckets.length);
        return buckets[index];
    }
}
