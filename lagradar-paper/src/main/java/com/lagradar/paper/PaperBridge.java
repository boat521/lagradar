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
package com.lagradar.paper;

import com.lagradar.LagRadar;
import com.lagradar.alert.AlertMessage;
import com.lagradar.census.CategoryCounts;
import com.lagradar.command.Permissions;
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
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Supplies Lag Radar's engine with data from a Paper server. */
public final class PaperBridge implements PlatformBridge {

    private final Plugin plugin;
    private final PaperScheduler scheduler;
    private final LrLogger logger;
    private final MemoryMXBean memory = ManagementFactory.getMemoryMXBean();

    /** Reused across chunks so the census allocates nothing per chunk. */
    private final CategoryCounts scratch = CategoryCounts.empty();

    private PlatformInfo cachedInfo;

    public PaperBridge(Plugin plugin, PaperScheduler scheduler, LrLogger logger) {
        this.plugin = plugin;
        this.scheduler = scheduler;
        this.logger = logger;
    }

    @Override
    public PlatformInfo info() {
        // Effectively static, and assembling it walks the plugin list, so it is
        // cached rather than rebuilt on every report.
        if (cachedInfo == null) {
            cachedInfo = buildInfo();
        }
        return cachedInfo;
    }

    private PlatformInfo buildInfo() {
        List<String> plugins = new ArrayList<>();
        for (Plugin other : Bukkit.getPluginManager().getPlugins()) {
            plugins.add(other.getPluginMeta().getName() + " " + other.getPluginMeta().getVersion());
        }
        plugins.sort(String::compareToIgnoreCase);

        return new PlatformInfo(
                Bukkit.getName(),
                Bukkit.getVersion(),
                Bukkit.getMinecraftVersion(),
                System.getProperty("java.version", "unknown"),
                System.getProperty("os.name", "unknown"),
                System.getProperty("os.arch", "unknown"),
                Runtime.getRuntime().availableProcessors(),
                ManagementFactory.getRuntimeMXBean().getUptime(),
                ManagementFactory.getRuntimeMXBean().getInputArguments(),
                plugins);
    }

    @Override
    public ServerSample sampleServer() {
        long gcCount = 0L;
        long gcMillis = 0L;
        for (var collector : ManagementFactory.getGarbageCollectorMXBeans()) {
            long count = collector.getCollectionCount();
            long time = collector.getCollectionTime();
            if (count > 0L) {
                gcCount += count;
            }
            if (time > 0L) {
                gcMillis += time;
            }
        }

        int loadedChunks = 0;
        for (World world : Bukkit.getWorlds()) {
            loadedChunks += world.getChunkCount();
        }

        var heap = memory.getHeapMemoryUsage();
        return new ServerSample(
                Bukkit.getOnlinePlayers().size(),
                heap.getUsed(),
                heap.getMax() > 0L ? heap.getMax() : heap.getCommitted(),
                gcCount,
                gcMillis,
                loadedChunks,
                Bukkit.getWorlds().size());
    }

    @Override
    public List<WorldRef> worlds() {
        List<WorldRef> refs = new ArrayList<>(Bukkit.getWorlds().size());
        for (World world : Bukkit.getWorlds()) {
            refs.add(toRef(world));
        }
        return refs;
    }

    @Override
    public WorldTotals worldTotals(WorldRef ref) {
        World world = Bukkit.getWorld(ref.name());
        if (world == null) {
            return new WorldTotals(ref, 0, 0, 0);
        }
        return new WorldTotals(ref, world.getEntityCount(), world.getTileEntityCount(),
                world.getChunkCount());
    }

    @Override
    public long walkChunks(WorldRef ref, long resumeToken, ChunkCensusSink sink) {
        World world = Bukkit.getWorld(ref.name());
        if (world == null) {
            return WALK_COMPLETE;
        }

        Chunk[] chunks = world.getLoadedChunks();

        // The token is an index and is explicitly advisory: chunks load and unload
        // between ticks, so it is clamped rather than trusted to identify a chunk.
        int index = (int) Math.clamp(resumeToken, 0L, chunks.length);

        while (index < chunks.length) {
            Chunk chunk = chunks[index];
            index++;

            if (!chunk.isLoaded()) {
                continue;
            }

            scratch.clear();
            countChunk(chunk, scratch);

            if (!sink.accept(new ChunkKey(chunk.getX(), chunk.getZ()), scratch)) {
                return index;
            }
        }
        return WALK_COMPLETE;
    }

    private static void countChunk(Chunk chunk, CategoryCounts counts) {
        for (Entity entity : chunk.getEntities()) {
            counts.addEntity(PaperCategories.of(entity));
        }
        // `false` returns live BlockStates rather than snapshot copies. With snapshots
        // this would allocate a full copy of every block entity in every loaded chunk
        // on every census, which is exactly the kind of cost this tool exists to find.
        for (BlockState state : chunk.getTileEntities(false)) {
            counts.addBlockEntity(PaperCategories.of(state.getType()));
        }
    }

    @Override
    public ChunkDetail inspectChunk(WorldRef ref, int chunkX, int chunkZ) {
        World world = Bukkit.getWorld(ref.name());
        ChunkKey key = new ChunkKey(chunkX, chunkZ);
        if (world == null || !world.isChunkLoaded(chunkX, chunkZ)) {
            return ChunkDetail.notLoaded(ref, key);
        }

        Chunk chunk = world.getChunkAt(chunkX, chunkZ);
        CategoryCounts counts = CategoryCounts.empty();
        Map<String, Integer> entityTypes = new HashMap<>();
        Map<String, Integer> blockEntityTypes = new HashMap<>();

        for (Entity entity : chunk.getEntities()) {
            counts.addEntity(PaperCategories.of(entity));
            entityTypes.merge(entity.getType().getKey().toString(), 1, Integer::sum);
        }
        for (BlockState state : chunk.getTileEntities(false)) {
            counts.addBlockEntity(PaperCategories.of(state.getType()));
            blockEntityTypes.merge(state.getType().getKey().toString(), 1, Integer::sum);
        }

        return new ChunkDetail(ref, key, true, counts, entityTypes, blockEntityTypes);
    }

    /**
     * Delivers an alert to console and to staff who asked to receive them.
     *
     * <p>Never broadcast. Ordinary players learning the server is struggling helps
     * nobody and tends to make a bad evening worse.
     */
    @Override
    public void dispatchAlert(AlertMessage message) {
        var component = PaperTextRenderer.render(message.body());
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.hasPermission(Permissions.ALERTS) || player.hasPermission(Permissions.ADMIN)) {
                player.sendMessage(component);
            }
        }
        logger.info(message.plainSummary());
    }

    @Override
    public LrScheduler scheduler() {
        return scheduler;
    }

    @Override
    public Path dataDirectory() {
        return plugin.getDataFolder().toPath();
    }

    @Override
    public LrLogger logger() {
        return logger;
    }

    static WorldRef toRef(World world) {
        return new WorldRef(world.getName(), world.getEnvironment().name().toLowerCase(
                java.util.Locale.ROOT));
    }

    /** Online player names, so reports can redact them. */
    public static List<String> onlinePlayerNames() {
        List<String> names = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            names.add(player.getName());
        }
        return names;
    }

    @Override
    public String toString() {
        return LagRadar.NAME + " Paper bridge";
    }
}
