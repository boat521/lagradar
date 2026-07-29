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
 * One second of aggregated tick data.
 *
 * <p>Buckets are allocated once at startup and reused as the ring wraps, so a server
 * running for a year allocates exactly as much as one running for a minute.
 */
final class SecondBucket {

    private final int[] histogram = new int[MsptHistogram.BUCKETS];
    private int tickCount;
    private long sumNanos;
    private long maxNanos;

    /** Hot path: called once per tick. Allocation-free. */
    void record(long nanos) {
        tickCount++;
        sumNanos += nanos;
        if (nanos > maxNanos) {
            maxNanos = nanos;
        }
        histogram[MsptHistogram.bucketFor(nanos)]++;
    }

    void reset() {
        tickCount = 0;
        sumNanos = 0L;
        maxNanos = 0L;
        java.util.Arrays.fill(histogram, 0);
    }

    void mergeInto(int[] target) {
        for (int i = 0; i < MsptHistogram.BUCKETS; i++) {
            target[i] += histogram[i];
        }
    }

    /** Number of ticks in this second at or above {@code thresholdNanos}. */
    int countAtOrAbove(long thresholdNanos) {
        int total = 0;
        for (int i = 0; i < MsptHistogram.BUCKETS; i++) {
            if (histogram[i] == 0) {
                continue;
            }
            // A bucket contributes only when its whole range is at or above the
            // threshold; partial buckets are resolved by the max, which is exact.
            if (MsptHistogram.lowerBoundMs(i) * 1_000_000.0 >= thresholdNanos) {
                total += histogram[i];
            }
        }
        return total;
    }

    boolean isEmpty() {
        return tickCount == 0;
    }

    int tickCount() {
        return tickCount;
    }

    long sumNanos() {
        return sumNanos;
    }

    long maxNanos() {
        return maxNanos;
    }
}
