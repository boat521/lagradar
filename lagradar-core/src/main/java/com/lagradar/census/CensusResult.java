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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A completed census pass across every world.
 *
 * <p>Only whole passes are published. A partially scanned pass would make entity
 * counts appear to collapse and recover on every cycle, which would both look broken
 * and corrupt the growth comparison that hotspot ranking depends on.
 */
public final class CensusResult {

    private static final CensusResult EMPTY =
            new CensusResult(Map.of(), 0, 0L, 0.0);

    private final Map<WorldRef, WorldCensus> worlds;
    private final int totalChunksScanned;
    private final long completedAtMillis;
    private final double serverMedianWeightedPerChunk;

    public CensusResult(
            Map<WorldRef, WorldCensus> worlds,
            int totalChunksScanned,
            long completedAtMillis,
            double serverMedianWeightedPerChunk) {
        this.worlds = Collections.unmodifiableMap(new LinkedHashMap<>(worlds));
        this.totalChunksScanned = totalChunksScanned;
        this.completedAtMillis = completedAtMillis;
        this.serverMedianWeightedPerChunk = serverMedianWeightedPerChunk;
    }

    public static CensusResult empty() {
        return EMPTY;
    }

    public Map<WorldRef, WorldCensus> worlds() {
        return worlds;
    }

    /** @return the world's census, or null when that world was not scanned */
    public WorldCensus world(WorldRef world) {
        return worlds.get(world);
    }

    public List<WorldCensus> allWorlds() {
        return List.copyOf(worlds.values());
    }

    public int totalChunksScanned() {
        return totalChunksScanned;
    }

    public long completedAtMillis() {
        return completedAtMillis;
    }

    /** Typical weighted cost of a loaded chunk across the whole server. */
    public double serverMedianWeightedPerChunk() {
        return serverMedianWeightedPerChunk;
    }

    public boolean hasData() {
        return !worlds.isEmpty();
    }

    public CategoryCounts totals() {
        CategoryCounts totals = CategoryCounts.empty();
        for (WorldCensus census : worlds.values()) {
            totals.add(census.counts());
        }
        return totals;
    }
}
