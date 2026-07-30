package com.lagradar.census;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.config.LagRadarConfig;
import com.lagradar.fake.FakeClock;
import com.lagradar.fake.FakePlatformBridge;
import com.lagradar.fake.FakeWorld;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * The census is the only expensive thing Lag Radar does, so these tests exist to
 * prove the claim that it cannot cause a tick spike regardless of world size.
 */
class CensusCursorTest {

    private static final long MS = 1_000_000L;

    private record Setup(FakeClock clock, FakePlatformBridge bridge, CensusCursor cursor) {
    }

    private static Setup setup(int chunks, int itemsEach, long perChunkNanos) {
        FakeClock clock = new FakeClock();
        FakeWorld world = new FakeWorld("world", "overworld");
        for (int i = 0; i < chunks; i++) {
            world.withEntities(i, 0, EntityCategory.ITEM, itemsEach);
        }
        FakePlatformBridge bridge = new FakePlatformBridge(clock, Path.of("build", "tmp")).addWorld(world);
        bridge.setPerChunkCostNanos(perChunkNanos);
        CensusCursor cursor = new CensusCursor(bridge, LagRadarConfig.defaults(), clock.nanosSupplier());
        return new Setup(clock, bridge, cursor);
    }

    @Test
    void stopsWhenTheBudgetIsSpentAndResumesWhereItLeftOff() {
        Setup s = setup(500, 20, 100_000L);

        assertFalse(s.cursor().tick(1500 * 1000L, 0L), "500 chunks cannot finish inside one 1.5ms tick");
        assertTrue(s.cursor().chunksProcessedLastTick() <= 16,
                "processed " + s.cursor().chunksProcessedLastTick() + " chunks in a 1.5ms budget");

        int passes = 1;
        while (!s.cursor().tick(1500 * 1000L, 0L)) {
            passes++;
            assertTrue(passes < 500, "cursor failed to make progress");
        }

        assertTrue(passes >= 30, "a 500-chunk world should span many ticks, took " + passes);
        assertEquals(500, s.cursor().latest().totalChunksScanned(), "every chunk seen exactly once");
    }

    @Test
    void overrunIsBoundedToASingleChunk() {
        // This is the guarantee. Work per tick is capped no matter how large the
        // world is, so the diagnostic tool cannot become the thing it diagnoses.
        Setup s = setup(200, 20, 200_000L);

        long before = s.clock().nanos();
        s.cursor().tick(1 * MS, 0L);
        long spent = s.clock().nanos() - before;

        assertTrue(spent <= 1 * MS + 200_000L,
                "budget 1ms plus at most one 200us chunk, but spent " + spent + "ns");
    }

    @Test
    void aHugeWorldStillRespectsTheBudget() {
        Setup s = setup(20_000, 5, 50_000L);
        long before = s.clock().nanos();
        s.cursor().tick(1500 * 1000L, 0L);
        assertTrue(s.clock().nanos() - before <= 1550 * 1000L,
                "20k chunks must not change the per-tick cost");
    }

    @Test
    void completedPassProducesPerWorldTotals() {
        FakeClock clock = new FakeClock();
        FakeWorld overworld = new FakeWorld("world", "overworld");
        for (int i = 0; i < 10; i++) {
            overworld.withEntities(i, 0, EntityCategory.ITEM, 30);
        }
        FakeWorld nether = new FakeWorld("world_nether", "the_nether");
        for (int i = 0; i < 5; i++) {
            nether.withEntities(i, 0, EntityCategory.ITEM, 10);
        }
        FakePlatformBridge bridge = new FakePlatformBridge(clock, Path.of("build", "tmp"))
                .addWorld(overworld)
                .addWorld(nether);
        CensusCursor cursor = new CensusCursor(bridge, LagRadarConfig.defaults(), clock.nanosSupplier());

        while (!cursor.tick(Long.MAX_VALUE / 4, 0L)) {
            // Run to completion.
        }

        CensusResult result = cursor.latest();
        assertEquals(300, result.world(overworld.ref()).counts().of(EntityCategory.ITEM));
        assertEquals(50, result.world(nether.ref()).counts().of(EntityCategory.ITEM));
        assertEquals(15, result.totalChunksScanned());
    }

    @Test
    void latestIsUsableBeforeTheFirstPassCompletes() {
        // A status command during the very first census must not throw or block.
        Setup s = setup(500, 20, 100_000L);
        s.cursor().tick(100_000L, 0L);
        assertTrue(s.cursor().latest().worlds().isEmpty(),
                "an incomplete pass must not be published as if it were a full picture");
    }

    @Test
    void aCompletedPassIsNotOverwrittenByAPartialOne() {
        // Hotspot views read `latest()` continuously. Publishing a half-scanned pass
        // would make counts appear to collapse and then recover every cycle.
        Setup s = setup(40, 100, 10_000L);
        while (!s.cursor().tick(Long.MAX_VALUE / 4, 0L)) {
            // Complete a full pass.
        }
        int fullTotal = s.cursor().latest().world(s.bridge().world("world").ref())
                .counts().of(EntityCategory.ITEM);

        s.cursor().tick(20_000L, 0L);
        assertEquals(fullTotal, s.cursor().latest().world(s.bridge().world("world").ref())
                .counts().of(EntityCategory.ITEM));
    }

    @Test
    void growthBetweenPassesIsRecoverable() {
        // Growth is the strongest false-positive filter in hotspot ranking, so the
        // previous pass's value has to survive into the next one.
        Setup s = setup(5, 400, 1_000L);
        while (!s.cursor().tick(Long.MAX_VALUE / 4, 0L)) {
            // First pass.
        }
        s.bridge().world("world").setEntities(0, 0, EntityCategory.ITEM, 3400);
        while (!s.cursor().tick(Long.MAX_VALUE / 4, 0L)) {
            // Second pass.
        }

        WorldCensus census = s.cursor().latest().world(s.bridge().world("world").ref());
        assertEquals(400, census.topChunks().previousWeightedFor(
                        new com.lagradar.platform.ChunkKey(0, 0)) / EntityCategory.ITEM.defaultWeight(),
                1.0, "previous pass value must be retained for growth comparison");
    }

    @Test
    void emptyServerDoesNotBreakTheCursor() {
        FakeClock clock = new FakeClock();
        FakePlatformBridge bridge = new FakePlatformBridge(clock, Path.of("build", "tmp"))
                .addWorld(new FakeWorld("world", "overworld"));
        CensusCursor cursor = new CensusCursor(bridge, LagRadarConfig.defaults(), clock.nanosSupplier());

        assertTrue(cursor.tick(MS, 0L), "a world with no chunks completes immediately");
        assertEquals(0, cursor.latest().totalChunksScanned());
    }
}
