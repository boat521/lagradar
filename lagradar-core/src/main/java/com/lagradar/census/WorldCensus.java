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

import com.lagradar.platform.WorldRef;

/**
 * One world's census results.
 *
 * @param medianWeightedPerChunk the typical loaded chunk's weighted cost in this
 *                               world; hotspot density is measured against this
 *                               rather than an absolute number, so "unusual" means
 *                               unusual for this server
 */
public final class WorldCensus {

    private final WorldRef world;
    private final CategoryCounts counts;
    private final TopChunks topChunks;
    private final int chunksScanned;
    private final double totalWeighted;
    private final double medianWeightedPerChunk;

    public WorldCensus(
            WorldRef world,
            CategoryCounts counts,
            TopChunks topChunks,
            int chunksScanned,
            double totalWeighted,
            double medianWeightedPerChunk) {
        this.world = world;
        this.counts = counts;
        this.topChunks = topChunks;
        this.chunksScanned = chunksScanned;
        this.totalWeighted = totalWeighted;
        this.medianWeightedPerChunk = medianWeightedPerChunk;
    }

    public WorldRef world() {
        return world;
    }

    public CategoryCounts counts() {
        return counts;
    }

    public TopChunks topChunks() {
        return topChunks;
    }

    public int chunksScanned() {
        return chunksScanned;
    }

    public double totalWeighted() {
        return totalWeighted;
    }

    public double medianWeightedPerChunk() {
        return medianWeightedPerChunk;
    }
}
