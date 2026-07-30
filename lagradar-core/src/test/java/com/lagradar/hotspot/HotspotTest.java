package com.lagradar.hotspot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.census.BlockEntityCategory;
import com.lagradar.census.CategoryCounts;
import com.lagradar.census.EntityCategory;
import com.lagradar.census.TopChunks;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.platform.ChunkKey;
import com.lagradar.platform.WorldRef;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class HotspotTest {

    private static final WorldRef WORLD = new WorldRef("world", "overworld");
    private static final LagRadarConfig CONFIG = LagRadarConfig.defaults();

    private static CategoryCounts items(int count) {
        CategoryCounts counts = CategoryCounts.empty();
        counts.addEntities(EntityCategory.ITEM, count);
        return counts;
    }

    private static CategoryCounts of(EntityCategory category, int count) {
        CategoryCounts counts = CategoryCounts.empty();
        counts.addEntities(category, count);
        return counts;
    }

    private static CategoryCounts hoppers(int count) {
        CategoryCounts counts = CategoryCounts.empty();
        counts.addBlockEntities(BlockEntityCategory.HOPPER, count);
        return counts;
    }

    private static List<TopChunks.Entry> entriesAt(int[][] coordinates, int itemsEach) {
        List<TopChunks.Entry> entries = new ArrayList<>();
        for (int[] coordinate : coordinates) {
            CategoryCounts counts = items(itemsEach);
            entries.add(new TopChunks.Entry(
                    new ChunkKey(coordinate[0], coordinate[1]), itemsEach, itemsEach, counts));
        }
        return entries;
    }

    // ------------------------------------------------------------------ scoring

    @Test
    void growingClusterOutranksALargerStaticOne() {
        // The single most important ranking property. An established farm is almost
        // never why things changed ten minutes ago; a cluster that just appeared
        // very well might be, and that is what an admin needs pointed out.
        HotspotScorer scorer = new HotspotScorer(CONFIG);

        double staticBig = scorer.score(items(3000), 1, 200.0, 3000.0, false);
        double growingSmaller = scorer.score(items(1500), 1, 200.0, 200.0, true);

        assertTrue(growingSmaller > staticBig,
                "growing 1500 (" + growingSmaller + ") should outrank static 3000 (" + staticBig + ")");
    }

    @Test
    void villagersOutweighPassiveMobsPerEntity() {
        HotspotScorer scorer = new HotspotScorer(CONFIG);
        assertTrue(scorer.score(of(EntityCategory.VILLAGER, 100), 1, 100.0, 250.0, false)
                        > scorer.score(of(EntityCategory.PASSIVE, 100), 1, 100.0, 50.0, false),
                "villager brain and workstation processing costs far more than passive AI");
    }

    @Test
    void displayEntitiesBarelyRegister() {
        HotspotScorer scorer = new HotspotScorer(CONFIG);
        assertTrue(scorer.score(of(EntityCategory.DISPLAY, 2000), 1, 100.0, 200.0, false)
                        < scorer.score(items(500), 1, 100.0, 500.0, false),
                "2000 item frames must not outrank 500 dropped items");
    }

    @Test
    void densityIsRelativeToTheServersOwnMedianChunk() {
        // 500 items is alarming on a clean survival world and unremarkable on a
        // farm server. A fixed threshold would be wrong for one of them.
        HotspotScorer scorer = new HotspotScorer(CONFIG);
        double onCleanServer = scorer.score(items(500), 1, 20.0, 500.0, false);
        double onFarmServer = scorer.score(items(500), 1, 2000.0, 500.0, false);
        assertTrue(onCleanServer > onFarmServer);
    }

    @Test
    void emptyAreaScoresZero() {
        assertEquals(0.0, new HotspotScorer(CONFIG).score(CategoryCounts.empty(), 1, 100.0, 0.0, false), 0.0001);
    }

    @Test
    void onsetCoincidenceRaisesTheScore() {
        HotspotScorer scorer = new HotspotScorer(CONFIG);
        assertTrue(scorer.score(items(1000), 1, 100.0, 500.0, true)
                > scorer.score(items(1000), 1, 100.0, 500.0, false));
    }

    // --------------------------------------------------------------- clustering

    @Test
    void adjacentChunksMergeIntoOneArea() {
        List<Hotspot> hotspots = new AreaClusterer(CONFIG)
                .cluster(entriesAt(new int[][] {{10, 10}, {11, 10}, {10, 11}, {11, 11}}, 500), WORLD);

        assertEquals(1, hotspots.size(),
                "one farm must report as one area, not four rows that bury everything else");
        assertEquals(2, hotspots.get(0).chunkSpan());
        assertEquals(4, hotspots.get(0).chunkCount());
    }

    @Test
    void distantChunksStaySeparate() {
        assertEquals(2, new AreaClusterer(CONFIG)
                .cluster(entriesAt(new int[][] {{10, 10}, {80, 80}}, 500), WORLD).size());
    }

    @Test
    void diagonalAdjacencyCounts() {
        assertEquals(1, new AreaClusterer(CONFIG)
                .cluster(entriesAt(new int[][] {{10, 10}, {11, 11}}, 500), WORLD).size(),
                "a diagonally laid-out build is still one build");
    }

    @Test
    void mergedAreaSumsItsChunkCounts() {
        Hotspot hotspot = new AreaClusterer(CONFIG)
                .cluster(entriesAt(new int[][] {{10, 10}, {11, 10}}, 500), WORLD).get(0);
        assertEquals(1000, hotspot.counts().of(EntityCategory.ITEM));
    }

    @Test
    void clusteringIsBoundedSoABusyWorldDoesNotBecomeOneArea() {
        // Without a span cap, a uniformly busy world collapses into a single
        // "hotspot" covering everything, which tells the admin nothing.
        List<int[]> line = new ArrayList<>();
        for (int x = 0; x < 200; x++) {
            line.add(new int[] {x, 0});
        }
        List<Hotspot> hotspots = new AreaClusterer(CONFIG)
                .cluster(entriesAt(line.toArray(new int[0][]), 300), WORLD);

        assertTrue(hotspots.size() > 1, "a 200-chunk line must not become one area");
        for (Hotspot hotspot : hotspots) {
            assertTrue(hotspot.chunkSpan() <= CONFIG.hotspots().maxClusterSpan() + 1,
                    "span " + hotspot.chunkSpan() + " exceeds the configured cap");
        }
    }

    @Test
    void singleChunkClusterIsValid() {
        Hotspot hotspot = new AreaClusterer(CONFIG)
                .cluster(entriesAt(new int[][] {{5, 5}}, 800), WORLD).get(0);
        assertEquals(1, hotspot.chunkSpan());
        assertEquals(new ChunkKey(5, 5), hotspot.center());
    }

    @Test
    void hotspotsComeBackHighestScoreFirst() {
        List<TopChunks.Entry> entries = new ArrayList<>();
        entries.add(new TopChunks.Entry(new ChunkKey(0, 0), 100.0, 100.0, items(100)));
        entries.add(new TopChunks.Entry(new ChunkKey(50, 50), 900.0, 900.0, items(900)));
        List<Hotspot> hotspots = new AreaClusterer(CONFIG).cluster(entries, WORLD);
        assertEquals(50, hotspots.get(0).center().x());
    }

    @Test
    void inspectCommandPointsAtTheArea() {
        Hotspot hotspot = new AreaClusterer(CONFIG)
                .cluster(entriesAt(new int[][] {{-26, 73}}, 500), WORLD).get(0);
        assertEquals("/lagradar inspect world -26 73", hotspot.inspectCommand());
    }

    // ------------------------------------------------------------ evidence grades

    private static Hotspot hotspotWith(CategoryCounts counts) {
        return Hotspot.single(WORLD, new ChunkKey(-26, 73), 100.0, counts, List.of());
    }

    @Test
    void measuredCountsAreGradedObserved() {
        List<Reason> reasons = new ReasonBuilder(CONFIG)
                .build(hotspotWith(items(3412)), 3412.0, false, 100.0);

        Reason countReason = reasons.stream()
                .filter(r -> r.text().contains("3,412"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no reason mentioned the count: " + reasons));
        assertEquals(EvidenceGrade.OBSERVED, countReason.grade(), "a count we measured is a fact");
    }

    @Test
    void growthNearOnsetIsGradedCorrelatedAndNeverWordedAsCausal() {
        List<Reason> reasons = new ReasonBuilder(CONFIG)
                .build(hotspotWith(items(3412)), 400.0, true, 100.0);

        Reason correlated = reasons.stream()
                .filter(r -> r.grade() == EvidenceGrade.CORRELATED)
                .findFirst()
                .orElseThrow(() -> new AssertionError("expected correlated evidence: " + reasons));

        assertTrue(correlated.text().toLowerCase(Locale.ROOT).contains("grew"),
                correlated.text());
        String lower = correlated.text().toLowerCase(Locale.ROOT);
        assertFalse(lower.contains("caus"), "temporal coincidence is correlation, not causation");
        assertFalse(lower.contains("because"));
    }

    @Test
    void staticClusterIsGivenNoCorrelatedEvidenceAtAll() {
        // The honesty case. An area that did not change cannot be correlated with
        // a change in performance, and must not be dressed up as though it were.
        List<Reason> reasons = new ReasonBuilder(CONFIG)
                .build(hotspotWith(items(3412)), 3412.0, false, 100.0);

        assertTrue(reasons.stream().noneMatch(r -> r.grade() == EvidenceGrade.CORRELATED),
                "unchanged cluster was given temporal evidence: " + reasons);
    }

    @Test
    void growthWithoutOnsetCoincidenceIsObservedNotCorrelated() {
        List<Reason> reasons = new ReasonBuilder(CONFIG)
                .build(hotspotWith(items(3412)), 400.0, false, 100.0);

        assertTrue(reasons.stream().noneMatch(r -> r.grade() == EvidenceGrade.CORRELATED),
                "growth that did not line up with the slowdown is just a measurement");
        assertTrue(reasons.stream().anyMatch(
                r -> r.text().toLowerCase(Locale.ROOT).contains("grown")), reasons.toString());
    }

    @Test
    void denseHoppersProduceAKnownPatternReason() {
        List<Reason> reasons = new ReasonBuilder(CONFIG)
                .build(hotspotWith(hoppers(240)), 0.0, false, 100.0);
        assertTrue(reasons.stream().anyMatch(r -> r.grade() == EvidenceGrade.KNOWN_PATTERN));
    }

    @Test
    void everyReasonCarriesAGrade() {
        CategoryCounts mixed = items(2000);
        mixed.addBlockEntities(BlockEntityCategory.HOPPER, 120);
        mixed.addEntities(EntityCategory.VILLAGER, 60);

        List<Reason> reasons = new ReasonBuilder(CONFIG).build(hotspotWith(mixed), 500.0, true, 80.0);
        assertFalse(reasons.isEmpty());
        assertTrue(reasons.stream().allMatch(r -> r.grade() != null));
    }

    @Test
    void reasonsAreOrderedStrongestEvidenceFirst() {
        CategoryCounts mixed = items(2000);
        mixed.addBlockEntities(BlockEntityCategory.HOPPER, 120);

        List<Reason> reasons = new ReasonBuilder(CONFIG).build(hotspotWith(mixed), 400.0, true, 80.0);
        int firstKnownPattern = -1;
        int lastObserved = -1;
        for (int i = 0; i < reasons.size(); i++) {
            if (reasons.get(i).grade() == EvidenceGrade.OBSERVED) {
                lastObserved = i;
            }
            if (reasons.get(i).grade() == EvidenceGrade.KNOWN_PATTERN && firstKnownPattern < 0) {
                firstKnownPattern = i;
            }
        }
        assertTrue(firstKnownPattern < 0 || lastObserved < firstKnownPattern,
                "measurements should precede general patterns: " + reasons);
    }

    @Test
    void trivialAreaProducesNoInventedReasons() {
        assertTrue(new ReasonBuilder(CONFIG).build(hotspotWith(items(3)), 0.0, false, 100.0).isEmpty(),
                "three items warrants no explanation at all");
    }
}
