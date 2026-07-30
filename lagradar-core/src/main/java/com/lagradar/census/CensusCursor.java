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

import com.lagradar.config.LagRadarConfig;
import com.lagradar.platform.ChunkKey;
import com.lagradar.platform.PlatformBridge;
import com.lagradar.platform.WorldRef;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Counts entities and block entities across every loaded chunk, a little at a time.
 *
 * <p>This is the only genuinely expensive thing Lag Radar does, and the design exists
 * entirely to stop that expense ever landing on a single tick. It is a <b>cursor,
 * not a loop</b>: each call processes chunks until its time budget is spent, then
 * stops and resumes on the next tick from exactly where it left off.
 *
 * <p>The consequence is that per-tick cost is capped by configuration rather than by
 * world size. A twenty-thousand-chunk server costs the same per tick as a
 * hundred-chunk one; it simply takes more ticks to complete a pass. That is what
 * makes it safe to say the diagnostics cannot become the lag.
 *
 * <p>Overrun is bounded to a single chunk, because the budget is checked after each
 * chunk rather than before.
 *
 * <p><b>Threading:</b> server thread only. Entity and block entity access is not safe
 * off it.
 */
public final class CensusCursor {

    private final PlatformBridge bridge;
    private final LongSupplier nanoClock;
    private final LongSupplier millisClock;

    private LagRadarConfig config;

    private List<WorldRef> passWorlds = List.of();
    private int worldIndex;
    private long resumeToken;

    private Map<WorldRef, WorldBuilder> inProgress = new LinkedHashMap<>();
    private volatile CensusResult latest = CensusResult.empty();

    private int chunksProcessedLastTick;
    private long totalChunksScannedThisPass;
    private long lastPassCompletedMillis;

    public CensusCursor(PlatformBridge bridge, LagRadarConfig config, LongSupplier nanoClock) {
        this(bridge, config, nanoClock, System::currentTimeMillis);
    }

    public CensusCursor(
            PlatformBridge bridge,
            LagRadarConfig config,
            LongSupplier nanoClock,
            LongSupplier millisClock) {
        this.bridge = bridge;
        this.config = config;
        this.nanoClock = nanoClock;
        this.millisClock = millisClock;
    }

    /** Applies new configuration without disturbing an in-flight pass. */
    public void reconfigure(LagRadarConfig config) {
        this.config = config;
    }

    /**
     * Does up to {@code budgetNanos} of census work, starting a new pass only once
     * {@code intervalMillis} has elapsed since the last one completed.
     *
     * <p>The interval gate is essential, not cosmetic. Without it the cursor begins a
     * fresh pass the instant one finishes, so it spends its full budget on every tick
     * forever rather than the configured slice of the time — and the per-chunk
     * history that growth comparison depends on collapses to a few seconds.
     *
     * @return true when this call completed a full pass across all worlds
     */
    public boolean tick(long budgetNanos, long intervalMillis) {
        chunksProcessedLastTick = 0;

        if (passWorlds.isEmpty()) {
            long now = millisClock.getAsLong();
            if (lastPassCompletedMillis > 0L && now - lastPassCompletedMillis < intervalMillis) {
                return false;
            }
            beginPass();
            if (passWorlds.isEmpty()) {
                return false;
            }
        }

        long deadline = nanoClock.getAsLong() + budgetNanos;

        double[] entityWeights = config.hotspots().entityWeightArray();
        double[] blockWeights = config.hotspots().blockEntityWeightArray();

        while (worldIndex < passWorlds.size()) {
            WorldRef world = passWorlds.get(worldIndex);
            WorldBuilder builder = inProgress.computeIfAbsent(world,
                    ref -> new WorldBuilder(ref, config.diagnostics().topChunksPerWorld()));

            long token = bridge.walkChunks(world, resumeToken, (key, counts) -> {
                builder.accept(key, counts, entityWeights, blockWeights);
                chunksProcessedLastTick++;
                totalChunksScannedThisPass++;
                return nanoClock.getAsLong() < deadline;
            });

            if (token != PlatformBridge.WALK_COMPLETE) {
                resumeToken = token;
                return false;
            }

            worldIndex++;
            resumeToken = 0L;
        }

        publish();
        return true;
    }

    /** The most recently completed pass. Safe to read from any thread. */
    public CensusResult latest() {
        return latest;
    }

    public int chunksProcessedLastTick() {
        return chunksProcessedLastTick;
    }

    private void beginPass() {
        passWorlds = bridge.worlds();
        worldIndex = 0;
        resumeToken = 0L;
        totalChunksScannedThisPass = 0L;
        // Builders persist across passes so TopChunks keeps its previous-pass values,
        // which is what makes growth comparison possible at all.
        Map<WorldRef, WorldBuilder> carried = new LinkedHashMap<>();
        for (WorldRef world : passWorlds) {
            WorldBuilder existing = inProgress.get(world);
            if (existing != null) {
                existing.beginPass(lastPassCompletedMillis);
                carried.put(world, existing);
            }
        }
        inProgress = carried;
    }

    private void publish() {
        Map<WorldRef, WorldCensus> worlds = new LinkedHashMap<>();
        List<Double> allChunkWeights = new ArrayList<>();

        for (WorldRef world : passWorlds) {
            WorldBuilder builder = inProgress.get(world);
            if (builder != null) {
                worlds.put(world, builder.build());
                allChunkWeights.addAll(builder.chunkWeights());
            }
        }

        lastPassCompletedMillis = millisClock.getAsLong();
        latest = new CensusResult(worlds, (int) totalChunksScannedThisPass,
                lastPassCompletedMillis, median(allChunkWeights));

        // Rollover deliberately happens in beginPass rather than here, so the
        // just-published result's TopChunks stay intact while views read them.
        passWorlds = List.of();
    }

    private static double median(List<Double> values) {
        if (values.isEmpty()) {
            return 0.0;
        }
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 0
                ? (sorted.get(middle - 1) + sorted.get(middle)) / 2.0
                : sorted.get(middle);
    }

    /** Accumulates one world's pass. */
    private static final class WorldBuilder {

        private final WorldRef world;
        private final TopChunks topChunks;
        private CategoryCounts counts = CategoryCounts.empty();
        private List<Double> chunkWeights = new ArrayList<>();
        private int chunksScanned;
        private double totalWeighted;

        WorldBuilder(WorldRef world, int capacity) {
            this.world = world;
            this.topChunks = new TopChunks(capacity);
        }

        void beginPass(long completedAtMillis) {
            topChunks.rollover(completedAtMillis);
            counts = CategoryCounts.empty();
            chunkWeights = new ArrayList<>();
            chunksScanned = 0;
            totalWeighted = 0.0;
        }

        void accept(ChunkKey key, CategoryCounts chunkCounts, double[] entityWeights, double[] blockWeights) {
            chunksScanned++;
            counts.add(chunkCounts);

            double weighted = chunkCounts.weighted(entityWeights, blockWeights);
            totalWeighted += weighted;
            chunkWeights.add(weighted);

            if (weighted > 0.0) {
                // Retention is by raw weighted cost. Full scoring happens later, in
                // the hotspot scorer, where the server-wide median is known.
                topChunks.offer(key, weighted, weighted, chunkCounts);
            }
        }

        List<Double> chunkWeights() {
            return chunkWeights;
        }

        WorldCensus build() {
            return new WorldCensus(world, counts, topChunks, chunksScanned, totalWeighted,
                    median(chunkWeights));
        }
    }
}
