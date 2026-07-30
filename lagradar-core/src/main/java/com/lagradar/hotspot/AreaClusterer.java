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
package com.lagradar.hotspot;

import com.lagradar.census.CategoryCounts;
import com.lagradar.census.TopChunks;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.platform.ChunkKey;
import com.lagradar.platform.WorldRef;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Merges adjacent hot chunks into areas.
 *
 * <p>A farm rarely sits in exactly one chunk. Without this step a single build
 * produces nine nearly identical rows that crowd out every other candidate, and the
 * admin has to do the merging in their head. With it, they read "an area near
 * -412, 1180" and go there.
 *
 * <p>Uses 8-connectivity, since a diagonally arranged build is still one build, and
 * an explicit stack rather than recursion, because a pathological arrangement of
 * thousands of adjacent hot chunks must not overflow the server thread's stack.
 */
public final class AreaClusterer {

    private final LagRadarConfig config;

    public AreaClusterer(LagRadarConfig config) {
        this.config = config;
    }

    /**
     * Groups the retained chunks of one world into areas.
     *
     * @return areas ordered by score, highest first
     */
    public List<Hotspot> cluster(List<TopChunks.Entry> entries, WorldRef world) {
        if (entries.isEmpty()) {
            return List.of();
        }

        Map<Long, TopChunks.Entry> byKey = new HashMap<>();
        for (TopChunks.Entry entry : entries) {
            byKey.put(entry.key().packed(), entry);
        }

        Set<Long> visited = new HashSet<>();
        List<Hotspot> hotspots = new ArrayList<>();

        for (TopChunks.Entry seed : entries) {
            if (!visited.add(seed.key().packed())) {
                continue;
            }
            hotspots.add(growArea(seed, byKey, visited, world));
        }

        hotspots.sort(Comparator.comparingDouble(Hotspot::score).reversed());
        return List.copyOf(mergeNeighbours(hotspots));
    }

    /**
     * Merges areas whose centres sit close together.
     *
     * <p>The span cap stops a diffusely busy world collapsing into one meaningless
     * "hotspot", but it has a side effect: a genuinely large build gets chopped into
     * several adjacent areas. A live server reported one villager farm as three separate
     * entries at x472, which reads as three problems instead of one.
     *
     * <p>So after clustering, neighbours within the span are folded into the strongest of
     * them. The span cap still applies to the flood fill, so a uniform world does not
     * collapse; only genuinely co-located areas combine.
     */
    private List<Hotspot> mergeNeighbours(List<Hotspot> hotspots) {
        List<Hotspot> merged = new ArrayList<>(hotspots.size());
        Set<Integer> absorbed = new HashSet<>();

        for (int i = 0; i < hotspots.size(); i++) {
            if (absorbed.contains(i)) {
                continue;
            }
            Hotspot strongest = hotspots.get(i);
            CategoryCounts counts = strongest.counts().copy();
            List<ChunkKey> members = new ArrayList<>(strongest.members());
            double score = strongest.score();

            for (int j = i + 1; j < hotspots.size(); j++) {
                Hotspot other = hotspots.get(j);
                if (absorbed.contains(j) || !other.world().equals(strongest.world())) {
                    continue;
                }
                if (strongest.center().chebyshevDistance(other.center())
                        > config.hotspots().maxClusterSpan()) {
                    continue;
                }
                absorbed.add(j);
                counts.add(other.counts());
                members.addAll(other.members());
                score += other.score();
            }

            merged.add(new Hotspot(strongest.world(), strongest.center(),
                    strongest.chunkSpan(), members, score, counts, List.of()));
        }
        return merged;
    }

    private Hotspot growArea(
            TopChunks.Entry seed,
            Map<Long, TopChunks.Entry> byKey,
            Set<Long> visited,
            WorldRef world) {
        List<TopChunks.Entry> members = new ArrayList<>();
        Deque<TopChunks.Entry> pending = new ArrayDeque<>();
        pending.push(seed);

        int minX = seed.key().x();
        int maxX = minX;
        int minZ = seed.key().z();
        int maxZ = minZ;

        while (!pending.isEmpty()) {
            TopChunks.Entry current = pending.pop();
            members.add(current);

            int cx = current.key().x();
            int cz = current.key().z();

            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    ChunkKey neighbour = new ChunkKey(cx + dx, cz + dz);
                    TopChunks.Entry candidate = byKey.get(neighbour.packed());
                    if (candidate == null) {
                        continue;
                    }
                    // A cap on span stops a diffusely busy world collapsing into one
                    // meaningless area that says only "the server is busy".
                    if (Math.max(Math.max(maxX, neighbour.x()) - Math.min(minX, neighbour.x()),
                            Math.max(maxZ, neighbour.z()) - Math.min(minZ, neighbour.z()))
                            >= config.hotspots().maxClusterSpan()) {
                        continue;
                    }
                    if (!visited.add(neighbour.packed())) {
                        continue;
                    }
                    minX = Math.min(minX, neighbour.x());
                    maxX = Math.max(maxX, neighbour.x());
                    minZ = Math.min(minZ, neighbour.z());
                    maxZ = Math.max(maxZ, neighbour.z());
                    pending.push(candidate);
                }
            }
        }

        CategoryCounts merged = CategoryCounts.empty();
        double totalScore = 0.0;
        List<ChunkKey> memberKeys = new ArrayList<>(members.size());
        for (TopChunks.Entry member : members) {
            merged.add(member.counts());
            totalScore += member.score();
            memberKeys.add(member.key());
        }

        ChunkKey center = new ChunkKey((minX + maxX) / 2, (minZ + maxZ) / 2);
        int span = Math.max(maxX - minX, maxZ - minZ) + 1;

        return new Hotspot(world, center, span, memberKeys, totalScore, merged, List.of());
    }
}
