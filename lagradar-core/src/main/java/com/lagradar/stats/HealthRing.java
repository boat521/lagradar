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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Fixed-capacity ring of 1 Hz health samples.
 *
 * <p>Every query is defensive about thin data. A server that has been up for one
 * second must be able to answer {@code /lagradar status} without throwing, so the
 * empty and single-sample cases return neutral values rather than failing.
 */
public final class HealthRing {

    private final HealthSample[] samples;
    private long written;

    public HealthRing(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be positive, got " + capacity);
        }
        this.samples = new HealthSample[capacity];
    }

    public void add(HealthSample sample) {
        samples[(int) (written++ % samples.length)] = sample;
    }

    public int size() {
        return (int) Math.min(written, samples.length);
    }

    /** @return the newest sample, or {@code null} when nothing has been recorded yet */
    public HealthSample latest() {
        return written == 0L ? null : at(0);
    }

    /** Samples in the window, oldest first. */
    public List<HealthSample> lastSeconds(int seconds) {
        int span = Math.min(seconds, size());
        if (span <= 0) {
            return Collections.emptyList();
        }
        List<HealthSample> out = new ArrayList<>(span);
        for (int back = span - 1; back >= 0; back--) {
            out.add(at(back));
        }
        return out;
    }

    public double heapUsedFraction() {
        HealthSample latest = latest();
        return latest == null ? 0.0 : latest.heapFraction();
    }

    /**
     * Fraction of wall-clock time spent collecting garbage over the window.
     *
     * <p>Computed from the delta between the window's endpoints because the
     * underlying JMX counters are cumulative since JVM start. Using the raw totals
     * would report a lifetime average that never moves and never detects anything.
     *
     * <p>Clamped to 1.0: parallel collectors accrue time on several threads at once
     * and can legitimately report more GC time than wall time elapsed.
     */
    public double gcTimeFraction(int seconds) {
        HealthSample newest = latest();
        HealthSample oldest = oldestInWindow(seconds);
        if (newest == null || oldest == null || newest == oldest) {
            return 0.0;
        }
        long elapsedMillis = newest.epochMillis() - oldest.epochMillis();
        if (elapsedMillis <= 0L) {
            return 0.0;
        }
        long gcMillis = newest.gcTimeMillis() - oldest.gcTimeMillis();
        return Math.clamp(gcMillis / (double) elapsedMillis, 0.0, 1.0);
    }

    /**
     * Chunks loaded or unloaded per second, counting movement in both directions.
     *
     * <p>Net change is the wrong measure: a player flying with an elytra can churn
     * hundreds of chunks per second while the total loaded count barely moves.
     */
    public double chunkChurnPerSecond(int seconds) {
        List<HealthSample> window = lastSeconds(seconds + 1);
        if (window.size() < 2) {
            return 0.0;
        }
        long totalMovement = 0L;
        for (int i = 1; i < window.size(); i++) {
            totalMovement += Math.abs(window.get(i).loadedChunks() - window.get(i - 1).loadedChunks());
        }
        long elapsedMillis = window.get(window.size() - 1).epochMillis() - window.get(0).epochMillis();
        return elapsedMillis <= 0L ? 0.0 : totalMovement / (elapsedMillis / 1000.0);
    }

    /** Change in player count across the window; positive means an influx. */
    public int playerDelta(int seconds) {
        HealthSample newest = latest();
        HealthSample oldest = oldestInWindow(seconds);
        return newest == null || oldest == null ? 0 : newest.players() - oldest.players();
    }

    private HealthSample oldestInWindow(int seconds) {
        int span = Math.min(seconds, size());
        return span <= 0 ? null : at(span - 1);
    }

    /** @param back 0 is the newest sample */
    private HealthSample at(int back) {
        return samples[(int) Math.floorMod(written - 1 - back, samples.length)];
    }
}
