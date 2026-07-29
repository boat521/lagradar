package com.lagradar.hotspot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.census.CategoryCounts;
import com.lagradar.census.CensusResult;
import com.lagradar.census.EntityCategory;
import com.lagradar.census.TopChunks;
import com.lagradar.census.WorldCensus;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.platform.ChunkKey;
import com.lagradar.platform.WorldRef;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * These tests define the product's honesty. Two of them exist specifically to prove
 * Lag Radar declines to blame a location when the evidence points elsewhere or
 * nowhere, and they must not be weakened to make an implementation pass.
 */
class ContributorRankerTest {

    private static final LagRadarConfig CONFIG = LagRadarConfig.defaults();
    private static final WorldRef WORLD = new WorldRef("world", "overworld");

    private static Hotspot hotspot(int items, double score, List<Reason> reasons) {
        CategoryCounts counts = CategoryCounts.empty();
        counts.addEntities(EntityCategory.ITEM, items);
        return new Hotspot(WORLD, new ChunkKey(-26, 73), 1, 1, score, counts, reasons);
    }

    /** A big farm that has not changed: measurements only, no temporal evidence. */
    private static Hotspot staticFarm() {
        return hotspot(3000, 2000.0, List.of(Reason.observed("3,000 items in 1 chunk")));
    }

    /** A cluster that appeared alongside the slowdown. */
    private static Hotspot growingCluster() {
        return hotspot(3400, 9000.0, List.of(
                Reason.observed("3,400 items in 1 chunk"),
                Reason.correlated("This area grew 8.5x shortly before performance degraded")));
    }

    private static CensusResult censusWithMedian(double median) {
        return new CensusResult(Map.of(), 0, 0L, median);
    }

    private static RankingInputs inputs(
            List<Hotspot> hotspots, boolean degraded, double heap, double gc) {
        return new RankingInputs(hotspots, censusWithMedian(50.0), degraded, heap, gc, 0.0, 0, 20);
    }

    // ------------------------------------------------------- the two honesty tests

    @Test
    void gcThrashingOutranksAFarmThatHasNotChanged() {
        // The misdiagnosis this product exists to prevent. The farm has been there
        // all along; the heap is what changed. Sending the admin to demolish the
        // farm would waste their evening and not fix anything.
        List<Contributor> ranked = new ContributorRanker(CONFIG)
                .rank(inputs(List.of(staticFarm()), true, 0.94, 0.28));

        assertEquals(ContributorType.MEMORY_PRESSURE, ranked.get(0).type(),
                "ranked: " + ranked.stream().map(c -> c.type() + "@" + c.confidence()).toList());
    }

    @Test
    void sustainedLagWithAnUnremarkableWorldReportsUnknownAndPointsAtAProfiler() {
        // Manufacturing a plausible suspect here would be the most damaging thing
        // this tool could do, so the honest answer is a first-class outcome.
        List<Contributor> ranked = new ContributorRanker(CONFIG)
                .rank(inputs(List.of(), true, 0.45, 0.02));

        assertEquals(1, ranked.size());
        assertEquals(ContributorType.UNKNOWN, ranked.get(0).type());
        assertTrue(ranked.get(0).reasons().stream()
                        .anyMatch(r -> r.text().toLowerCase(Locale.ROOT).contains("profiler")),
                "when the world looks innocent, point the admin at the code");
    }

    // ------------------------------------------------------------------- ranking

    @Test
    void growingClusterOutranksMildMemoryUse() {
        List<Contributor> ranked = new ContributorRanker(CONFIG)
                .rank(inputs(List.of(growingCluster()), true, 0.70, 0.05));
        assertEquals(ContributorType.SPATIAL, ranked.get(0).type());
    }

    @Test
    void correlatedEvidenceBeatsSizeAlone() {
        // A smaller cluster with temporal evidence must outrank a larger one
        // without it, because size has never been a reason to believe causation.
        Hotspot bigStatic = hotspot(9000, 6000.0, List.of(Reason.observed("9,000 items in 1 chunk")));
        Hotspot smallGrowing = hotspot(900, 900.0, List.of(
                Reason.observed("900 items in 1 chunk"),
                Reason.correlated("This area grew 4.0x shortly before performance degraded")));

        List<Contributor> ranked = new ContributorRanker(CONFIG)
                .rank(inputs(List.of(bigStatic, smallGrowing), true, 0.4, 0.01));

        assertTrue(ranked.get(0).hasCorrelatedEvidence(),
                "top result should be the one with temporal evidence: "
                        + ranked.stream().map(Contributor::title).toList());
    }

    @Test
    void neverReturnsAnEmptyList() {
        // An empty result reads as a broken command rather than as an answer.
        assertFalse(new ContributorRanker(CONFIG).rank(RankingInputs.healthy()).isEmpty());
    }

    @Test
    void confidenceNeverReachesCertainty() {
        Hotspot overwhelming = hotspot(90_000, 900_000.0, List.of(
                Reason.observed("90,000 items"),
                Reason.correlated("This area grew 40x shortly before performance degraded")));

        List<Contributor> ranked = new ContributorRanker(CONFIG)
                .rank(inputs(List.of(overwhelming), true, 0.99, 0.5));

        for (Contributor contributor : ranked) {
            assertTrue(contributor.confidence() <= Contributor.MAX_CONFIDENCE,
                    contributor.type() + " claimed confidence " + contributor.confidence());
            assertTrue(contributor.confidence() < 1.0);
        }
    }

    @Test
    void healthyServerReportsNothingSuspiciousRatherThanUnknownLag() {
        List<Contributor> ranked = new ContributorRanker(CONFIG).rank(RankingInputs.healthy());
        assertEquals(ContributorType.UNKNOWN, ranked.get(0).type());
        assertFalse(ranked.get(0).reasons().stream()
                        .anyMatch(r -> r.text().toLowerCase(Locale.ROOT).contains("degraded")),
                "a healthy server must not be described as having an unexplained problem");
    }

    @Test
    void weakSpatialEvidenceIsFilteredOutEntirely() {
        Hotspot trivial = hotspot(30, 10.0, List.of(Reason.observed("30 items in 1 chunk")));
        List<Contributor> ranked = new ContributorRanker(CONFIG)
                .rank(inputs(List.of(trivial), true, 0.4, 0.01));

        assertEquals(ContributorType.UNKNOWN, ranked.get(0).type(),
                "a trivial cluster must not be promoted just because it is the only candidate");
    }

    @Test
    void chunkChurnIsReportedWhenPlayersAreTravellingHard() {
        List<Contributor> ranked = new ContributorRanker(CONFIG).rank(
                new RankingInputs(List.of(), censusWithMedian(50.0), true, 0.4, 0.01, 220.0, 0, 30));
        assertTrue(ranked.stream().anyMatch(c -> c.type() == ContributorType.CHUNK_CHURN));
    }

    @Test
    void playerInfluxIsReported() {
        List<Contributor> ranked = new ContributorRanker(CONFIG).rank(
                new RankingInputs(List.of(), censusWithMedian(50.0), true, 0.4, 0.01, 0.0, 45, 60));
        assertTrue(ranked.stream().anyMatch(c -> c.type() == ContributorType.PLAYER_LOAD));
    }

    @Test
    void worldImbalanceIsReportedWhenOneDimensionDominates() {
        Map<WorldRef, WorldCensus> worlds = new LinkedHashMap<>();
        WorldRef nether = new WorldRef("world_nether", "the_nether");
        worlds.put(WORLD, new WorldCensus(WORLD, CategoryCounts.empty(),
                new TopChunks(8), 100, 1000.0, 10.0));
        worlds.put(nether, new WorldCensus(nether, CategoryCounts.empty(),
                new TopChunks(8), 100, 9000.0, 90.0));

        List<Contributor> ranked = new ContributorRanker(CONFIG).rank(new RankingInputs(
                List.of(), new CensusResult(worlds, 200, 0L, 50.0), true, 0.4, 0.01, 0.0, 0, 20));

        assertTrue(ranked.stream().anyMatch(c -> c.type() == ContributorType.WORLD_IMBALANCE),
                "ranked: " + ranked.stream().map(Contributor::title).toList());
    }

    @Test
    void resultsAreCappedToTheConfiguredLimit() {
        List<Hotspot> many = List.of(
                growingCluster(), growingCluster(), growingCluster(),
                growingCluster(), growingCluster(), growingCluster(), growingCluster());
        assertTrue(new ContributorRanker(CONFIG).rank(inputs(many, true, 0.4, 0.01)).size()
                <= CONFIG.hotspots().limit());
    }

    @Test
    void confidenceLabelsAreReadableWithoutUnderstandingTheNumber() {
        assertEquals("strong evidence",
                Contributor.of(ContributorType.MEMORY_PRESSURE, "x", 0.9, List.of()).confidenceLabel());
        assertEquals("little evidence",
                Contributor.of(ContributorType.SPATIAL, "x", 0.1, List.of()).confidenceLabel());
    }
}
