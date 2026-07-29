package com.lagradar.fake;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.census.CategoryCounts;
import com.lagradar.census.EntityCategory;
import com.lagradar.platform.ChunkCensusSink;
import com.lagradar.platform.ChunkKey;
import com.lagradar.platform.PlatformBridge;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The fake is load-bearing: every detector, census, and scenario test trusts it to
 * model the SPI contract faithfully. These tests pin the parts that are easy to get
 * wrong, especially the resume protocol.
 */
class FakePlatformBridgeTest {

    private static FakePlatformBridge bridgeWithChunks(int chunkCount, int itemsEach) {
        FakeClock clock = new FakeClock();
        FakeWorld world = new FakeWorld("world", "overworld");
        for (int i = 0; i < chunkCount; i++) {
            world.withEntities(i, 0, EntityCategory.ITEM, itemsEach);
        }
        return new FakePlatformBridge(clock, Path.of("build", "tmp")).addWorld(world);
    }

    /** Collects visited chunks and stops after {@code limit} of them. */
    private static ChunkCensusSink sinkStoppingAfter(List<ChunkKey> visited, int limit) {
        return (key, counts) -> {
            visited.add(key);
            return visited.size() % limit != 0;
        };
    }

    @Test
    void walkVisitsEveryChunkExactlyOnce() {
        FakePlatformBridge bridge = bridgeWithChunks(100, 50);
        List<ChunkKey> visited = new ArrayList<>();

        long token = bridge.walkChunks(bridge.world("world").ref(), 0L, (key, counts) -> {
            visited.add(key);
            return true;
        });

        assertEquals(PlatformBridge.WALK_COMPLETE, token);
        assertEquals(100, visited.size());
        assertEquals(100, visited.stream().distinct().count());
    }

    @Test
    void walkResumesExactlyWhereItStoppedWithNoRepeatsAndNoGaps() {
        // The census depends entirely on this contract. If resumption skipped or
        // repeated chunks, hotspot counts would be silently wrong.
        FakePlatformBridge bridge = bridgeWithChunks(100, 50);
        List<ChunkKey> visited = new ArrayList<>();

        long token = bridge.walkChunks(bridge.world("world").ref(), 0L, sinkStoppingAfter(visited, 30));
        assertEquals(30, visited.size(), "the sink stopped the walk after 30 chunks");
        assertTrue(token > 0L && token != PlatformBridge.WALK_COMPLETE);

        token = bridge.walkChunks(bridge.world("world").ref(), token, (key, counts) -> {
            visited.add(key);
            return true;
        });

        assertEquals(PlatformBridge.WALK_COMPLETE, token);
        assertEquals(100, visited.size(), "resume covered the remaining 70");
        assertEquals(100, visited.stream().distinct().count(), "no chunk visited twice");
    }

    @Test
    void outOfRangeResumeTokenIsClampedRatherThanThrowing() {
        // Chunks unload between ticks on a real server, so a stale token must degrade
        // gracefully instead of taking the census down with an exception.
        FakePlatformBridge bridge = bridgeWithChunks(10, 5);
        long token = bridge.walkChunks(bridge.world("world").ref(), 9_999L, (key, counts) -> true);
        assertEquals(PlatformBridge.WALK_COMPLETE, token);
    }

    @Test
    void perChunkCostAdvancesTheClockSoBudgetTestsAreDeterministic() {
        FakeClock clock = new FakeClock();
        FakeWorld world = new FakeWorld("world", "overworld");
        for (int i = 0; i < 10; i++) {
            world.withEntities(i, 0, EntityCategory.ITEM, 1);
        }
        FakePlatformBridge bridge = new FakePlatformBridge(clock, Path.of("build", "tmp")).addWorld(world);
        bridge.setPerChunkCostNanos(100_000L);

        long before = clock.nanos();
        bridge.walkChunks(world.ref(), 0L, (key, counts) -> true);
        assertEquals(1_000_000L, clock.nanos() - before, "ten chunks at 100us each");
    }

    @Test
    void countsPassedToTheSinkReflectTheWorldContents() {
        FakePlatformBridge bridge = bridgeWithChunks(3, 250);
        List<Integer> itemCounts = new ArrayList<>();
        bridge.walkChunks(bridge.world("world").ref(), 0L, (key, counts) -> {
            itemCounts.add(counts.of(EntityCategory.ITEM));
            return true;
        });
        assertEquals(List.of(250, 250, 250), itemCounts);
    }

    @Test
    void mutatingAWorldIsVisibleToTheNextWalk() {
        // Growing clusters are simulated by mutation, so this must hold.
        FakePlatformBridge bridge = bridgeWithChunks(1, 400);
        bridge.world("world").setEntities(0, 0, EntityCategory.ITEM, 3400);

        CategoryCounts[] seen = new CategoryCounts[1];
        bridge.walkChunks(bridge.world("world").ref(), 0L, (key, counts) -> {
            seen[0] = counts.copy();
            return true;
        });
        assertEquals(3400, seen[0].of(EntityCategory.ITEM));
    }

    @Test
    void worldTotalsAggregateAcrossChunks() {
        FakePlatformBridge bridge = bridgeWithChunks(20, 30);
        assertEquals(600, bridge.worldTotals(bridge.world("world").ref()).entities());
        assertEquals(20, bridge.worldTotals(bridge.world("world").ref()).loadedChunks());
    }
}
