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

import com.lagradar.census.WorldCensus;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.text.Texts;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Decides what is worth pointing an admin at, and admits when nothing is.
 *
 * <p>This class carries the product's central promise. Two design choices implement
 * it:
 *
 * <ol>
 *   <li><b>Non-spatial contributors compete on equal footing.</b> If the heap is
 *       thrashing and the mob farm has not changed in a week, memory wins. A tool
 *       that can only name places will name a place every time, and sending an admin
 *       to demolish an innocent farm is worse than saying nothing.
 *   <li><b>{@code UNKNOWN} is a real answer.</b> When nothing clears the evidence
 *       bar, the honest output is "the world looks unremarkable, the problem is
 *       probably in code, here is what to try next" — not whichever candidate scored
 *       least badly.
 * </ol>
 *
 * <p>{@link #rank} never returns an empty list. Silence would read as a broken
 * command rather than as an answer.
 */
public final class ContributorRanker {

    /** Chunk churn above which exploration or chunk loaders become worth mentioning. */
    private static final double CHURN_THRESHOLD = 40.0;

    /** Share of server-wide weighted cost that counts as one dimension dominating. */
    private static final double IMBALANCE_SHARE = 0.75;

    /**
     * Ceiling on world-imbalance confidence.
     *
     * <p>Kept below what a strong spatial finding can reach. "The overworld is busy"
     * is a far weaker lead than a specific area, so it must never outrank one.
     */
    private static final double MAX_IMBALANCE_CONFIDENCE = 0.43;

    private final LagRadarConfig config;

    public ContributorRanker(LagRadarConfig config) {
        this.config = config;
    }

    public List<Contributor> rank(RankingInputs inputs) {
        List<Contributor> candidates = new ArrayList<>(4);

        addSpatial(candidates, inputs);
        addMemoryPressure(candidates, inputs);
        addChunkChurn(candidates, inputs);
        addPlayerLoad(candidates, inputs);
        addWorldImbalance(candidates, inputs);

        candidates.removeIf(candidate -> candidate.confidence() < config.hotspots().minConfidence());
        candidates.sort(Comparator.comparingDouble(Contributor::confidence).reversed());

        if (candidates.isEmpty()) {
            return List.of(unknown(inputs));
        }
        return List.copyOf(candidates.subList(0, Math.min(candidates.size(), config.hotspots().limit())));
    }

    // -------------------------------------------------------------------- spatial

    /**
     * Minimum weighted cost before an area is worth naming at all.
     *
     * <p>Density alone is not enough. On a live server "61 other blocks across 11 chunks"
     * was ranked as a suspect, purely because the server-wide median chunk was almost
     * empty. Signs and banners are free to tick; a comparison that promotes them is
     * measuring the wrong thing.
     */
    private static final double MIN_ABSOLUTE_COST = 150.0;

    private void addSpatial(List<Contributor> candidates, RankingInputs inputs) {
        HotspotScorer scorer = new HotspotScorer(config);
        for (Hotspot hotspot : inputs.hotspots()) {
            if (hotspot.score() < config.hotspots().minScore()) {
                continue;
            }
            if (scorer.weightedCost(hotspot.counts()) < MIN_ABSOLUTE_COST) {
                continue;
            }
            candidates.add(Contributor.spatial(hotspot, spatialConfidence(hotspot, inputs)));
        }
    }

    /**
     * How much an area's evidence actually supports it.
     *
     * <p>Correlated evidence carries the most weight, because timing is the only
     * signal that speaks to <em>why</em> rather than merely <em>what</em>.
     *
     * <p>Magnitude still counts for a good deal though, and an earlier version
     * under-weighted it badly: on a live server an area holding 2,940 items and 480
     * villagers during a genuine slowdown was reported as "weak evidence", which
     * reads as Lag Radar not knowing what it had plainly found. Overwhelming
     * concentration is strong evidence of <em>where the load is</em>. That is not the
     * same as proof of cause, and the evidence grades on each reason carry that
     * distinction — the confidence figure should not also be doing that job by
     * pretending not to notice.
     */
    private double spatialConfidence(Hotspot hotspot, RankingInputs inputs) {
        double confidence = 0.25;

        if (hotspot.reasons().stream().anyMatch(r -> r.grade() == EvidenceGrade.CORRELATED)) {
            confidence += 0.35;
        }

        double median = Math.max(inputs.census().serverMedianWeightedPerChunk(), 1.0);
        double perChunk = hotspot.score() / Math.max(hotspot.chunkCount(), 1);
        confidence += Math.clamp(perChunk / (median * 25.0), 0.0, 0.35);

        // Only meaningful while something is actually wrong. Listing areas on a
        // healthy server as if they were suspects would be alarmist.
        if (!inputs.degraded()) {
            confidence -= 0.20;
        }
        return confidence;
    }

    // --------------------------------------------------------------------- memory

    private void addMemoryPressure(List<Contributor> candidates, RankingInputs inputs) {
        double heapThreshold = config.thresholds().memoryHeapFraction();
        double gcThreshold = config.thresholds().memoryGcFraction();
        if (inputs.heapFraction() < heapThreshold || inputs.gcFraction() < gcThreshold) {
            return;
        }

        double confidence = 0.5
                + Math.clamp((inputs.heapFraction() - heapThreshold) * 2.0, 0.0, 0.2)
                + Math.clamp((inputs.gcFraction() - gcThreshold) * 1.5, 0.0, 0.25);

        candidates.add(Contributor.of(ContributorType.MEMORY_PRESSURE,
                "Memory pressure (garbage collection)",
                confidence,
                List.of(
                        Reason.observed(String.format(Locale.ROOT,
                                "Heap is %s full and %s of wall-clock time is being spent collecting garbage",
                                Texts.percentText(inputs.heapFraction()),
                                Texts.percentText(inputs.gcFraction()))),
                        Reason.knownPattern(
                                "When the heap runs short the server pauses to collect garbage, "
                                        + "which shows up as tick lag no matter what is in the world"))));
    }

    // ---------------------------------------------------------------- chunk churn

    private void addChunkChurn(List<Contributor> candidates, RankingInputs inputs) {
        if (inputs.chunkChurnPerSecond() < CHURN_THRESHOLD) {
            return;
        }
        double confidence = 0.3 + Math.clamp(
                (inputs.chunkChurnPerSecond() - CHURN_THRESHOLD) / 400.0, 0.0, 0.35);

        candidates.add(Contributor.of(ContributorType.CHUNK_CHURN,
                "Chunk loading activity",
                confidence,
                List.of(
                        Reason.observed(String.format(Locale.ROOT,
                                "About %.0f chunks are loading or unloading per second",
                                inputs.chunkChurnPerSecond())),
                        Reason.knownPattern(
                                "Rapid chunk loading is usually players exploring or travelling fast, "
                                        + "or chunk loaders keeping distant areas active"))));
    }

    // ---------------------------------------------------------------- player load

    private void addPlayerLoad(List<Contributor> candidates, RankingInputs inputs) {
        if (inputs.playerDelta() < 15 || inputs.players() <= 0) {
            return;
        }
        double relativeIncrease = inputs.playerDelta() / (double) Math.max(inputs.players(), 1);
        if (relativeIncrease < 0.3) {
            return;
        }

        candidates.add(Contributor.of(ContributorType.PLAYER_LOAD,
                "Player count increase",
                0.3 + Math.clamp(relativeIncrease * 0.4, 0.0, 0.3),
                List.of(
                        Reason.observed(inputs.playerDelta() + " more players than a minute ago ("
                                + inputs.players() + " online)"),
                        Reason.knownPattern(
                                "More players means more loaded chunks, more entities being ticked "
                                        + "and more work per tick"))));
    }

    // ------------------------------------------------------------ world imbalance

    /**
     * Reports when one dimension carries a disproportionate share of the work.
     *
     * <p>Only meaningful as a <em>comparison</em>, which requires at least two
     * dimensions that are actually carrying load. A live Paper server showed why:
     * with the nether and end loaded but empty, this fired "100% of the load is in
     * world" and outranked the genuine hotspot. That sentence is true, useless, and
     * actively harmful when it displaces something actionable.
     *
     * <p>Also capped below the spatial ceiling, because knowing <em>which world</em>
     * is busy is a much weaker lead than knowing which area.
     */
    private void addWorldImbalance(List<Contributor> candidates, RankingInputs inputs) {
        if (!inputs.degraded() || !inputs.census().hasData()) {
            return;
        }

        List<WorldCensus> loaded = inputs.census().allWorlds().stream()
                .filter(world -> world.totalWeighted() > 0.0 && world.chunksScanned() > 0)
                .toList();
        if (loaded.size() < 2) {
            return;
        }

        double total = loaded.stream().mapToDouble(WorldCensus::totalWeighted).sum();
        if (total <= 0.0) {
            return;
        }

        for (WorldCensus world : loaded) {
            double share = world.totalWeighted() / total;
            if (share < IMBALANCE_SHARE || share >= 0.999) {
                continue;
            }
            candidates.add(Contributor.of(ContributorType.WORLD_IMBALANCE,
                    "Most activity is in " + world.world().name(),
                    Math.min(MAX_IMBALANCE_CONFIDENCE,
                            0.28 + Math.clamp((share - IMBALANCE_SHARE) * 1.2, 0.0, 0.15)),
                    List.of(Reason.observed(String.format(Locale.ROOT,
                            "%s of the server's entity and block entity load is in %s",
                            Texts.percentText(share), world.world().name())))));
        }
    }

    // -------------------------------------------------------------------- unknown

    /**
     * The honest fallback.
     *
     * <p>Says plainly what was checked, that it looked unremarkable, and where to go
     * next. Manufacturing a plausible-sounding suspect here would be the single most
     * damaging thing this product could do.
     */
    private Contributor unknown(RankingInputs inputs) {
        List<Reason> reasons = new ArrayList<>(3);

        if (inputs.degraded()) {
            reasons.add(Reason.observed(
                    "Performance is degraded, but nothing in the world stands out enough to name"));
            reasons.add(Reason.observed(
                    "Entity and block entity distribution looks ordinary, and memory looks healthy"));
            reasons.add(Reason.knownPattern(
                    "When the world looks unremarkable the cost is usually in code rather than "
                            + "in a location. A JVM profiler such as Spark will show which code is "
                            + "actually spending the time"));
        } else {
            reasons.add(Reason.observed("Performance is healthy and nothing needs attention"));
        }

        return Contributor.of(ContributorType.UNKNOWN,
                inputs.degraded() ? "No clear contributor identified" : "Nothing suspicious",
                inputs.degraded() ? 0.0 : 0.0,
                reasons);
    }
}
