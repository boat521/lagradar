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
import com.lagradar.config.LagRadarConfig;

/**
 * Ranks how suspicious an area is.
 *
 * <p>Four factors multiply together, and the choice of factors is what separates a
 * useful hotspot list from a list of the biggest farms on the server:
 *
 * <ol>
 *   <li><b>Weighted cost.</b> Raw counts scaled by how expensive each kind of thing
 *       actually is to tick.
 *   <li><b>Density relative to this server's own median chunk.</b> Five hundred items
 *       is remarkable on a clean survival world and unremarkable on a farm server.
 *       Comparing against a fixed number would be wrong for most servers.
 *   <li><b>Growth.</b> Weighted heavily, and the strongest false-positive filter
 *       available. A cluster that has sat there for months is rarely the reason
 *       things changed ten minutes ago; one that appeared in the last two minutes
 *       very well might be.
 *   <li><b>Coincidence with onset.</b> The only factor that ties spatial evidence to
 *       the timeline, and the only one that can produce a {@code CORRELATED} grade.
 * </ol>
 */
public final class HotspotScorer {

    /** Density is clamped so one enormous chunk cannot dominate purely on ratio. */
    private static final double MIN_DENSITY = 0.5;
    private static final double MAX_DENSITY = 8.0;

    private final LagRadarConfig config;
    private final double[] entityWeights;
    private final double[] blockWeights;

    public HotspotScorer(LagRadarConfig config) {
        this.config = config;
        this.entityWeights = config.hotspots().entityWeightArray();
        this.blockWeights = config.hotspots().blockEntityWeightArray();
    }

    public double weightedCost(CategoryCounts counts) {
        return counts.weighted(entityWeights, blockWeights);
    }

    /**
     * @param chunkCount           how many chunks the area spans
     * @param serverMedianWeighted typical weighted cost of a single loaded chunk
     * @param previousWeighted     this area's weighted cost on the previous census pass
     * @param grewNearOnset        whether the growth lines up with when performance changed
     */
    public double score(
            CategoryCounts counts,
            int chunkCount,
            double serverMedianWeighted,
            double previousWeighted,
            boolean grewNearOnset) {
        double weighted = weightedCost(counts);
        if (weighted <= 0.0) {
            return 0.0;
        }
        return weighted
                * density(weighted, chunkCount, serverMedianWeighted)
                * growth(weighted, previousWeighted)
                * (grewNearOnset ? config.hotspots().onsetCoincidenceMultiplier() : 1.0);
    }

    /**
     * How concentrated the area is, relative to an ordinary chunk on this server.
     *
     * <p>Measured <b>per chunk</b>. Comparing an eight-chunk cluster's total against a
     * one-chunk median would reward size twice — once through the weighted total and
     * again through the ratio — and promote any large stretch of ordinary terrain into
     * a hotspot.
     */
    double density(double weighted, int chunkCount, double serverMedianWeighted) {
        double perChunk = weighted / Math.max(chunkCount, 1);
        return Math.clamp(perChunk / Math.max(serverMedianWeighted, 1.0), MIN_DENSITY, MAX_DENSITY);
    }

    /**
     * Growth multiplier.
     *
     * <p>An area with no prior record scores neutrally rather than as brand new. It
     * might have just appeared, or it might simply have fallen below the retention
     * cutoff last pass — and there is no way to tell which. Treating absence of
     * evidence as evidence of newness is exactly the overclaiming this product exists
     * to avoid, and on the first census after startup it would flag the whole world.
     */
    double growth(double weighted, double previousWeighted) {
        if (previousWeighted <= 0.0) {
            return 1.0;
        }
        double relativeIncrease = (weighted - previousWeighted) / previousWeighted;
        return 1.0 + Math.clamp(relativeIncrease, 0.0, config.hotspots().growthWeight());
    }

    /** How many times over it grew, for reason text. */
    public static double growthFactor(double weighted, double previousWeighted) {
        return previousWeighted <= 0.0 ? 0.0 : weighted / previousWeighted;
    }
}
