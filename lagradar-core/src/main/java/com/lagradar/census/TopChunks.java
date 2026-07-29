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
package com.lagradar.census;

import com.lagradar.platform.ChunkKey;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * The highest-scoring chunks from one census pass, and only those.
 *
 * <p>Retaining a full chunk map would make Lag Radar's memory use scale with world
 * size, which is exactly the kind of thing a diagnostics tool must not do. Keeping
 * the top N per world bounds memory independently of how large the server is.
 *
 * <p>The previous pass's weighted values are also retained, because comparing a
 * cluster against its own recent past is the single strongest signal available for
 * separating a genuinely new problem from a farm that has sat there harmlessly for
 * months.
 */
public final class TopChunks {

    /** One retained chunk. */
    public record Entry(ChunkKey key, double score, double weighted, CategoryCounts counts) {
    }

    private final int capacity;

    /** Min-heap on score, so the cheapest eviction is always at the head. */
    private final PriorityQueue<Entry> heap =
            new PriorityQueue<>(Comparator.comparingDouble(Entry::score));

    /**
     * How far back per-chunk history reaches.
     *
     * <p>Comparing only against the immediately previous pass gives roughly a
     * twenty-second memory, which is far too short. A cluster typically finishes
     * growing shortly <em>before</em> tick time rises, so by the time the server is
     * measurably degraded the last pass already shows the new, larger value and the
     * growth has vanished from view entirely.
     *
     * <p>Retention is by <b>age, not pass count</b>. Census cadence tightens from 20s
     * to 5s while the server is degraded, so a fixed number of passes would silently
     * shrink the window to a quarter of its length at precisely the moment the
     * history matters most.
     */
    private static final long RETENTION_MILLIS = 600_000L;

    /**
     * Minimum spacing between retained history samples.
     *
     * <p>History is <b>decimated</b> rather than kept at full resolution. Ten minutes
     * of 5-second passes would be 120 snapshots per world; one sample every 30
     * seconds answers "how did this look a few minutes ago" just as well for a
     * fifth of the memory. The immediately previous pass is kept separately at full
     * resolution, so short-term growth stays exact.
     */
    private static final long SAMPLE_SPACING_MILLIS = 30_000L;

    /** Hard ceiling, so a pathological cadence cannot grow this without bound. */
    private static final int MAX_RETAINED_PASSES = 32;

    /** Decimated history, oldest first. */
    private final ArrayDeque<Pass> history = new ArrayDeque<>(MAX_RETAINED_PASSES);

    /** The immediately previous pass, kept exact for short-term growth. */
    private Pass previousPass;

    /** Timestamp of the newest committed history sample. */
    private long lastSampledMillis;

    private Map<Long, Double> currentWeighted = new HashMap<>();

    /** One completed pass's per-chunk weighted values. */
    private record Pass(long completedAtMillis, Map<Long, Double> weighted) {
    }

    public TopChunks(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be positive, got " + capacity);
        }
        this.capacity = capacity;
    }

    /**
     * Offers a chunk for retention.
     *
     * @param counts copied on retention, since the census reuses its working instance
     */
    public void offer(ChunkKey key, double score, double weighted, CategoryCounts counts) {
        currentWeighted.put(key.packed(), weighted);

        if (heap.size() < capacity) {
            heap.offer(new Entry(key, score, weighted, counts.copy()));
            return;
        }
        Entry weakest = heap.peek();
        if (weakest != null && score > weakest.score()) {
            heap.poll();
            heap.offer(new Entry(key, score, weighted, counts.copy()));
        }
    }

    /** Retained chunks, highest score first. */
    public List<Entry> entries() {
        List<Entry> sorted = new ArrayList<>(heap);
        sorted.sort(Comparator.comparingDouble(Entry::score).reversed());
        return List.copyOf(sorted);
    }

    /**
     * This chunk's weighted total on the previous pass, or 0 when it was not seen.
     *
     * <p>Zero is the honest answer for an unseen chunk: it either did not exist or
     * was not notable enough to retain, and both mean "no prior evidence".
     */
    public double previousWeightedFor(ChunkKey key) {
        return previousPass == null ? 0.0 : previousPass.weighted().getOrDefault(key.packed(), 0.0);
    }

    /**
     * This chunk's weighted total as of the newest retained pass at or before
     * {@code atMillis}, or 0 when no such pass is retained.
     *
     * <p>Used to ask "how did this area look when the slowdown started", which is the
     * only comparison that can honestly support a {@code CORRELATED} grade.
     */
    public double weightedAtOrBefore(ChunkKey key, long atMillis) {
        Double value = null;
        for (Pass pass : history) {
            if (pass.completedAtMillis() <= atMillis) {
                value = pass.weighted().get(key.packed());
            }
        }
        return value == null ? 0.0 : value;
    }

    /** True when history reaches back to {@code atMillis}, so a comparison is meaningful. */
    public boolean hasHistoryBefore(long atMillis) {
        Pass oldest = history.peekFirst();
        return oldest != null && oldest.completedAtMillis() <= atMillis;
    }

    public boolean isEmpty() {
        return heap.isEmpty();
    }

    public int size() {
        return heap.size();
    }

    /**
     * Ends the current pass, pushing its values into the retained history.
     *
     * <p>Only the weighted totals carry over, not the counts, so the retained
     * comparison data stays a few kilobytes per world regardless of world size.
     */
    public void rollover(long completedAtMillis) {
        Pass pass = new Pass(completedAtMillis, currentWeighted);
        previousPass = pass;

        if (lastSampledMillis == 0L || completedAtMillis - lastSampledMillis >= SAMPLE_SPACING_MILLIS) {
            history.addLast(pass);
            lastSampledMillis = completedAtMillis;
        }

        while (!history.isEmpty()
                && (history.size() > MAX_RETAINED_PASSES
                        || completedAtMillis - history.peekFirst().completedAtMillis() > RETENTION_MILLIS)) {
            history.removeFirst();
        }

        currentWeighted = new HashMap<>();
        heap.clear();
    }
}
