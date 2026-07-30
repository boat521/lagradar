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

import com.lagradar.census.BlockEntityCategory;
import com.lagradar.census.CategoryCounts;
import com.lagradar.census.EntityCategory;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.text.Texts;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns measurements into explanations, each labelled with what it actually proves.
 *
 * <p>Every string produced here is written to survive being read by a sceptical
 * server admin who has been told before that their mob farm was the problem when it
 * was not. Nothing claims causation. Growth is described as having happened
 * alongside the slowdown, never as having produced it.
 *
 * <p>Reasons come out in a fixed order — measurements first, then temporal
 * coincidence, then general patterns — so the strongest evidence leads and output is
 * stable between runs.
 */
public final class ReasonBuilder {

    /** Below this, a category is not worth a line of its own. */
    private static final int MENTION_THRESHOLD = 25;

    /**
     * Categories named in the counts reason.
     *
     * <p>Two. Naming every category present produced "2,940 items, 480 villagers, 41
     * containers, 58 other blocks across 38 chunks" -- 94 characters, which wraps over two
     * lines of chat and is exactly the unreadability this is meant to avoid. The two most
     * expensive are what somebody acts on anyway.
     */
    private static final int MAX_NAMED_CATEGORIES = 2;

    /** Hopper count above which the known-pattern note is worth showing. */
    private static final int DENSE_HOPPER_THRESHOLD = 80;

    private static final int DENSE_VILLAGER_THRESHOLD = 40;

    private final LagRadarConfig config;
    private final HotspotScorer scorer;

    public ReasonBuilder(LagRadarConfig config) {
        this.config = config;
        this.scorer = new HotspotScorer(config);
    }

    /**
     * Builds the evidence list for an area.
     *
     * @param previousWeighted this area's weighted cost last census pass
     * @param grewNearOnset    whether that growth coincided with the slowdown starting
     * @param serverMedian     typical weighted cost of a chunk on this server
     */
    public List<Reason> build(
            Hotspot hotspot,
            double previousWeighted,
            boolean grewNearOnset,
            double serverMedian) {
        List<Reason> reasons = new ArrayList<>(4);
        CategoryCounts counts = hotspot.counts();

        addObservedCounts(reasons, hotspot, counts, serverMedian);
        addGrowthEvidence(reasons, hotspot, previousWeighted, grewNearOnset);
        addKnownPatterns(reasons, counts);

        return List.copyOf(reasons);
    }

    private void addObservedCounts(
            List<Reason> reasons, Hotspot hotspot, CategoryCounts counts, double serverMedian) {
        record Part(String text, double cost) {
        }
        List<Part> candidates = new ArrayList<>(4);

        double[] entityWeights = config.hotspots().entityWeightArray();
        for (EntityCategory category : EntityCategory.values()) {
            int count = counts.of(category);
            if (count >= MENTION_THRESHOLD) {
                candidates.add(new Part(Texts.numberText(count) + " "
                        + category.displayName().toLowerCase(Locale.ROOT),
                        count * entityWeights[category.ordinal()]));
            }
        }
        double[] blockWeights = config.hotspots().blockEntityWeightArray();
        for (BlockEntityCategory category : BlockEntityCategory.values()) {
            int count = counts.of(category);
            if (count >= MENTION_THRESHOLD) {
                candidates.add(new Part(Texts.numberText(count) + " "
                        + category.displayName().toLowerCase(Locale.ROOT),
                        count * blockWeights[category.ordinal()]));
            }
        }

        // Most expensive first, so the two that get named are the two that matter.
        candidates.sort((a, b) -> Double.compare(b.cost(), a.cost()));
        List<String> parts = new ArrayList<>(
                candidates.stream().limit(MAX_NAMED_CATEGORIES).map(Part::text).toList());
        if (candidates.size() > MAX_NAMED_CATEGORIES) {
            parts.add("more");
        }

        if (parts.isEmpty()) {
            return;
        }

        String area = hotspot.chunkCount() == 1
                ? " in 1 chunk"
                : " across " + hotspot.chunkCount() + " chunks";
        reasons.add(Reason.observed(capitalise(String.join(", ", parts) + area)));

        double weighted = scorer.weightedCost(counts);
        double density = weighted / Math.max(serverMedian, 1.0) / Math.max(hotspot.chunkCount(), 1);
        if (density >= 3.0) {
            // Past a certain point the exact multiple stops carrying information and
            // starts reading as noise, so it is described rather than printed.
            String comparison = density >= 100.0
                    ? "Far busier than a normal chunk here"
                    : String.format(Locale.ROOT,
                            "About %.0fx the load of a normal chunk here", density);
            reasons.add(Reason.observed(comparison));
        }
    }

    private void addGrowthEvidence(
            List<Reason> reasons, Hotspot hotspot, double previousWeighted, boolean grewNearOnset) {
        if (previousWeighted <= 0.0) {
            // Nothing was here before. Only meaningful as evidence when that absence was
            // measured across the run-up rather than merely unrecorded.
            if (grewNearOnset) {
                reasons.add(Reason.correlated(
                        "Appeared just before the slowdown"));
            }
            return;
        }
        double weighted = scorer.weightedCost(hotspot.counts());
        double factor = HotspotScorer.growthFactor(weighted, previousWeighted);
        if (factor < 1.5) {
            // A static cluster gets no temporal evidence at all. It cannot be
            // correlated with a change if it did not change.
            return;
        }

        String magnitude = String.format(Locale.ROOT, "%.1fx", factor);
        if (grewNearOnset) {
            reasons.add(Reason.correlated(
                    "Grew " + magnitude + " just before the slowdown"));
        } else {
            reasons.add(Reason.observed("Has grown " + magnitude + " since the last check"));
        }
    }

    /** Sentence-cases generated text, since counts naturally start with a digit. */
    private static String capitalise(String text) {
        if (text.isEmpty() || !Character.isLetter(text.charAt(0))) {
            return text;
        }
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private void addKnownPatterns(List<Reason> reasons, CategoryCounts counts) {
        int hoppers = counts.of(BlockEntityCategory.HOPPER);
        if (hoppers >= DENSE_HOPPER_THRESHOLD) {
            reasons.add(Reason.knownPattern(
                    "Hoppers check for items every tick, even when idle"));
        }

        int villagers = counts.of(EntityCategory.VILLAGER);
        if (villagers >= DENSE_VILLAGER_THRESHOLD) {
            reasons.add(Reason.knownPattern(
                    "Villagers are the most expensive mob to tick"));
        }

        int items = counts.of(EntityCategory.ITEM);
        if (items >= 1000) {
            reasons.add(Reason.knownPattern(
                    "Dropped items cost more when they cannot stack"));
        }

        int minecarts = counts.of(EntityCategory.MINECART);
        if (minecarts >= 30) {
            reasons.add(Reason.knownPattern(
                    "Hopper minecarts check for items constantly"));
        }
    }
}
