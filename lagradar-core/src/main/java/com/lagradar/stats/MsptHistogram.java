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
 * Fixed bucket layout shared by every {@link SecondBucket}.
 *
 * <p>Thirty-two buckets, finely spaced where healthy servers actually live (under
 * 25 ms) and coarsening toward the tail. Bucket selection is a linear scan rather
 * than a logarithm: at 32 comparisons it is faster than {@code Math.log} and, unlike
 * a computed index, cannot allocate or produce a NaN index for a zero-length tick.
 */
final class MsptHistogram {

    /** Exclusive upper bound of each bucket, in nanoseconds. The last bucket catches everything. */
    static final long[] UPPER_BOUND_NANOS = {
        1_000_000L, 2_000_000L, 3_000_000L, 4_000_000L,
        5_000_000L, 6_000_000L, 8_000_000L, 10_000_000L,
        12_000_000L, 15_000_000L, 18_000_000L, 22_000_000L,
        26_000_000L, 30_000_000L, 35_000_000L, 40_000_000L,
        45_000_000L, 50_000_000L, 60_000_000L, 70_000_000L,
        85_000_000L, 100_000_000L, 120_000_000L, 150_000_000L,
        180_000_000L, 220_000_000L, 270_000_000L, 330_000_000L,
        400_000_000L, 500_000_000L, 700_000_000L, Long.MAX_VALUE,
    };

    static final int BUCKETS = UPPER_BOUND_NANOS.length;

    /** Nominal upper bound used when interpolating inside the unbounded final bucket. */
    private static final double OVERFLOW_CEILING_MS = 1_000.0;

    private MsptHistogram() {
        throw new AssertionError("No instances.");
    }

    /** Hot path: called once per tick. Allocation-free. */
    static int bucketFor(long nanos) {
        for (int i = 0; i < BUCKETS; i++) {
            if (nanos < UPPER_BOUND_NANOS[i]) {
                return i;
            }
        }
        return BUCKETS - 1;
    }

    static double lowerBoundMs(int bucket) {
        return bucket == 0 ? 0.0 : UPPER_BOUND_NANOS[bucket - 1] / 1_000_000.0;
    }

    static double upperBoundMs(int bucket) {
        return bucket == BUCKETS - 1
                ? OVERFLOW_CEILING_MS
                : UPPER_BOUND_NANOS[bucket] / 1_000_000.0;
    }

    /**
     * Reads a percentile out of merged bucket counts, interpolating within the
     * containing bucket so values do not snap to bucket edges.
     *
     * @param counts     merged counts, length {@link #BUCKETS}
     * @param totalTicks sum of {@code counts}
     * @param percentile in (0, 1]
     * @return the percentile in milliseconds, or 0 when there is no data
     */
    static double percentile(int[] counts, long totalTicks, double percentile) {
        if (totalTicks <= 0) {
            return 0.0;
        }
        double targetRank = percentile * totalTicks;
        long cumulative = 0;
        for (int i = 0; i < BUCKETS; i++) {
            long next = cumulative + counts[i];
            if (next >= targetRank && counts[i] > 0) {
                double positionInBucket = (targetRank - cumulative) / counts[i];
                double lower = lowerBoundMs(i);
                return lower + (upperBoundMs(i) - lower) * positionInBucket;
            }
            cumulative = next;
        }
        return upperBoundMs(BUCKETS - 1);
    }
}
