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

    private Map<Long, Double> previousWeighted = new HashMap<>();
    private Map<Long, Double> currentWeighted = new HashMap<>();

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
        return previousWeighted.getOrDefault(key.packed(), 0.0);
    }

    public boolean isEmpty() {
        return heap.isEmpty();
    }

    public int size() {
        return heap.size();
    }

    /**
     * Ends the current pass: this pass's values become the comparison baseline for
     * the next one.
     *
     * <p>Only the weighted totals carry over, not the counts, so the retained
     * comparison data stays a couple of hundred bytes per world.
     */
    public void rollover() {
        previousWeighted = currentWeighted;
        currentWeighted = new HashMap<>();
        heap.clear();
    }
}
