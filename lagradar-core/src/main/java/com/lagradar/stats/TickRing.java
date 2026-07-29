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
 * Fixed-capacity ring of raw tick durations in nanoseconds.
 *
 * <p>This is the hottest code in Lag Radar: {@link #record} runs on the server thread
 * on every single tick. It must not allocate, lock, or block. The capacity is required
 * to be a power of two so the index wrap is a bitmask rather than a division.
 *
 * <p>The write counter is a {@code long}. An {@code int} counter would overflow after
 * roughly 3.4 years of uptime at 20 TPS and silently corrupt sample ordering.
 */
public final class TickRing {

    private final long[] values;
    private final int mask;
    private long written;

    public TickRing(int capacity) {
        if (capacity <= 0 || (capacity & (capacity - 1)) != 0) {
            throw new IllegalArgumentException("capacity must be a power of two, got " + capacity);
        }
        this.values = new long[capacity];
        this.mask = capacity - 1;
    }

    /** Hot path. Allocation-free and lock-free by construction. */
    public void record(long nanos) {
        values[(int) (written++ & mask)] = nanos;
    }

    public int size() {
        return (int) Math.min(written, values.length);
    }

    public int capacity() {
        return values.length;
    }

    public long totalRecorded() {
        return written;
    }

    /**
     * Reads a retained sample, newest first.
     *
     * @param backIndex 0 is the most recent sample
     */
    public long at(int backIndex) {
        int size = size();
        if (backIndex < 0 || backIndex >= size) {
            throw new IndexOutOfBoundsException("backIndex " + backIndex + " of " + size);
        }
        return values[(int) ((written - 1 - backIndex) & mask)];
    }
}
