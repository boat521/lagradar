package com.lagradar.fake;

import com.lagradar.alert.AlertMessage;
import com.lagradar.census.CategoryCounts;
import com.lagradar.platform.ChunkCensusSink;
import com.lagradar.platform.ChunkDetail;
import com.lagradar.platform.ChunkKey;
import com.lagradar.platform.LrLogger;
import com.lagradar.platform.LrScheduler;
import com.lagradar.platform.PlatformBridge;
import com.lagradar.platform.PlatformInfo;
import com.lagradar.platform.ServerSample;
import com.lagradar.platform.WorldRef;
import com.lagradar.platform.WorldTotals;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An in-memory server.
 *
 * <p>This is what makes the whole engine testable without booting Minecraft. It
 * models the parts of the SPI contract that are easy to get subtly wrong, in
 * particular the {@code walkChunks} resume protocol: the walk stops the instant the
 * sink declines, and the returned token resumes at exactly the next unvisited chunk.
 *
 * <p>It also charges simulated time per chunk, so budget-enforcement tests can prove
 * the census yields on schedule without depending on real wall-clock speed.
 */
public final class FakePlatformBridge implements PlatformBridge {

    private final FakeClock clock;
    private final Map<String, FakeWorld> worlds = new LinkedHashMap<>();
    private final List<AlertMessage> dispatchedAlerts = new ArrayList<>();
    private final Path dataDirectory;

    private int players;
    private long heapUsed = 2_000_000_000L;
    private long heapMax = 8_000_000_000L;
    private long gcCount;
    private long gcTimeMillis;

    /** Simulated cost charged to the nano clock for each chunk visited. */
    private long perChunkCostNanos;

    private int walkCallCount;

    public FakePlatformBridge(FakeClock clock, Path dataDirectory) {
        this.clock = clock;
        this.dataDirectory = dataDirectory;
    }

    public FakePlatformBridge addWorld(FakeWorld world) {
        worlds.put(world.ref().name(), world);
        return this;
    }

    public FakeWorld world(String name) {
        FakeWorld world = worlds.get(name);
        if (world == null) {
            throw new IllegalArgumentException("no such fake world: " + name);
        }
        return world;
    }

    public void setPerChunkCostNanos(long nanos) {
        this.perChunkCostNanos = nanos;
    }

    public void setPlayers(int players) {
        this.players = players;
    }

    public void setHeapFraction(double fraction) {
        this.heapUsed = (long) (heapMax * fraction);
    }

    /** Accrues GC time so {@code HealthRing.gcTimeFraction} sees a realistic delta. */
    public void accrueGc(long collections, long millis) {
        this.gcCount += collections;
        this.gcTimeMillis += millis;
    }

    public List<AlertMessage> dispatchedAlerts() {
        return List.copyOf(dispatchedAlerts);
    }

    public void clearAlerts() {
        dispatchedAlerts.clear();
    }

    public int walkCallCount() {
        return walkCallCount;
    }

    @Override
    public PlatformInfo info() {
        return new PlatformInfo(
                "FakeServer", "test", "26.2", "25.0.4", "TestOS", "x64", 8, 60_000L,
                List.of("-Xmx8G"), List.of("LagRadar 1.0.0"));
    }

    @Override
    public ServerSample sampleServer() {
        int loadedChunks = worlds.values().stream().mapToInt(FakeWorld::chunkCount).sum();
        return new ServerSample(players, heapUsed, heapMax, gcCount, gcTimeMillis,
                loadedChunks, worlds.size());
    }

    @Override
    public List<WorldRef> worlds() {
        return worlds.values().stream().map(FakeWorld::ref).toList();
    }

    @Override
    public WorldTotals worldTotals(WorldRef world) {
        FakeWorld fake = world(world.name());
        return new WorldTotals(world, fake.totalEntities(), fake.totalBlockEntities(), fake.chunkCount());
    }

    @Override
    public long walkChunks(WorldRef world, long resumeToken, ChunkCensusSink sink) {
        walkCallCount++;
        FakeWorld fake = world(world.name());
        List<Long> keys = fake.chunkKeys();

        // The token is an index and is explicitly advisory: chunks may have come and
        // gone since the previous call, so it is clamped rather than trusted.
        int index = (int) Math.clamp(resumeToken, 0L, keys.size());

        while (index < keys.size()) {
            long packed = keys.get(index);
            CategoryCounts counts = fake.countsFor(packed);
            index++;

            if (perChunkCostNanos > 0L) {
                clock.advanceNanos(perChunkCostNanos);
            }

            if (!sink.accept(ChunkKey.unpack(packed), counts)) {
                return index;
            }
        }
        return WALK_COMPLETE;
    }

    @Override
    public ChunkDetail inspectChunk(WorldRef world, int chunkX, int chunkZ) {
        FakeWorld fake = world(world.name());
        CategoryCounts counts = fake.countsFor(new ChunkKey(chunkX, chunkZ).packed());
        if (counts == null) {
            return ChunkDetail.notLoaded(world, new ChunkKey(chunkX, chunkZ));
        }
        return new ChunkDetail(world, new ChunkKey(chunkX, chunkZ), true, counts.copy(),
                Map.of("minecraft:item", counts.of(com.lagradar.census.EntityCategory.ITEM)),
                Map.of("minecraft:hopper", counts.of(com.lagradar.census.BlockEntityCategory.HOPPER)));
    }

    @Override
    public void dispatchAlert(AlertMessage message) {
        dispatchedAlerts.add(message);
    }

    @Override
    public LrScheduler scheduler() {
        return new LrScheduler() {
            @Override
            public void runAsync(Runnable task) {
                // Synchronous in tests: deterministic ordering beats realistic threading
                // when the thing under test is diagnostic logic rather than concurrency.
                task.run();
            }

            @Override
            public void runOnServerThread(Runnable task) {
                task.run();
            }

            @Override
            public boolean isServerThread() {
                return true;
            }
        };
    }

    @Override
    public Path dataDirectory() {
        return dataDirectory;
    }

    @Override
    public LrLogger logger() {
        return new LrLogger() {
            @Override
            public void info(String message) {
                // Silent in tests.
            }

            @Override
            public void warn(String message) {
                // Silent in tests.
            }

            @Override
            public void error(String message, Throwable throwable) {
                // Silent in tests.
            }

            @Override
            public void debug(String message) {
                // Silent in tests.
            }
        };
    }
}
