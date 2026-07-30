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
package com.lagradar.fabric;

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
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/** Supplies Lag Radar's engine with data from a Fabric server. */
final class FabricBridge implements PlatformBridge {

    private final MinecraftServer server;
    private final FabricScheduler scheduler;
    private final LrLogger logger;
    private final FabricPermissions permissions;
    private final MemoryMXBean memory = ManagementFactory.getMemoryMXBean();

    /**
     * Loaded chunks per level, maintained from Fabric's chunk events.
     *
     * <p>Minecraft 26 keeps {@code ChunkMap.getVisibleChunkIfPresent} protected, so there
     * is no public way to enumerate loaded chunks. Tracking load and unload events gives an
     * authoritative set without reflection or a mixin, and makes the walk a cheap iteration
     * over a snapshot rather than a scan.
     */
    private final Map<String, Set<Long>> loadedChunks = new ConcurrentHashMap<>();

    /** Reused across chunks so the census allocates nothing per chunk. */
    private final CategoryCounts scratch = CategoryCounts.empty();

    private PlatformInfo cachedInfo;

    FabricBridge(MinecraftServer server, FabricScheduler scheduler, LrLogger logger,
            FabricPermissions permissions) {
        this.server = server;
        this.scheduler = scheduler;
        this.logger = logger;
        this.permissions = permissions;
    }

    // ------------------------------------------------------- chunk bookkeeping

    void onChunkLoad(ServerLevel level, LevelChunk chunk) {
        loadedChunks
                .computeIfAbsent(levelName(level), key -> ConcurrentHashMap.newKeySet())
                .add(chunk.getPos().pack());
    }

    void onChunkUnload(ServerLevel level, LevelChunk chunk) {
        Set<Long> chunks = loadedChunks.get(levelName(level));
        if (chunks != null) {
            chunks.remove(chunk.getPos().pack());
        }
    }

    // ------------------------------------------------------------------ the SPI

    @Override
    public PlatformInfo info() {
        if (cachedInfo == null) {
            List<String> mods = new ArrayList<>();
            FabricLoader.getInstance().getAllMods().forEach(mod ->
                    mods.add(mod.getMetadata().getName() + " " + mod.getMetadata().getVersion()));
            mods.sort(String::compareToIgnoreCase);

            cachedInfo = new PlatformInfo(
                    "Fabric",
                    FabricLoader.getInstance().getModContainer("fabricloader")
                            .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
                            .orElse("unknown"),
                    server.getServerVersion(),
                    System.getProperty("java.version", "unknown"),
                    System.getProperty("os.name", "unknown"),
                    System.getProperty("os.arch", "unknown"),
                    Runtime.getRuntime().availableProcessors(),
                    ManagementFactory.getRuntimeMXBean().getUptime(),
                    ManagementFactory.getRuntimeMXBean().getInputArguments(),
                    mods);
        }
        return cachedInfo;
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

        int chunks = 0;
        int levels = 0;
        for (ServerLevel level : server.getAllLevels()) {
            chunks += level.getChunkSource().getLoadedChunksCount();
            levels++;
        }

        var heap = memory.getHeapMemoryUsage();
        return new ServerSample(
                server.getPlayerCount(),
                heap.getUsed(),
                heap.getMax() > 0L ? heap.getMax() : heap.getCommitted(),
                gcCount,
                gcMillis,
                chunks,
                levels);
    }

    @Override
    public List<WorldRef> worlds() {
        List<WorldRef> refs = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            refs.add(toRef(level));
        }
        return refs;
    }

    @Override
    public WorldTotals worldTotals(WorldRef ref) {
        ServerLevel level = findLevel(ref);
        if (level == null) {
            return new WorldTotals(ref, 0, 0, 0);
        }
        int entities = 0;
        for (Entity ignored : level.getAllEntities()) {
            entities++;
        }
        return new WorldTotals(ref, entities, 0, level.getChunkSource().getLoadedChunksCount());
    }

    /**
     * Walks loaded chunks, counting entities and block entities.
     *
     * <p>Entities are bucketed by chunk in one pass over the level rather than by asking
     * each chunk for its entities, because Minecraft stores entities in their own sections
     * and a per-chunk query is the more expensive way round.
     */
    @Override
    public long walkChunks(WorldRef ref, long resumeToken, ChunkCensusSink sink) {
        ServerLevel level = findLevel(ref);
        if (level == null) {
            return WALK_COMPLETE;
        }

        // Entity positions are gathered once per pass and reused across resumptions.
        Map<Long, CategoryCounts> entityCounts = resumeToken == 0L || pendingEntityCounts == null
                ? gatherEntityCounts(level)
                : pendingEntityCounts;
        pendingEntityCounts = entityCounts;

        Set<Long> tracked = loadedChunks.computeIfAbsent(
                ref.name(), key -> ConcurrentHashMap.newKeySet());

        // Any chunk holding an entity is loaded by definition, so it is folded into the
        // tracked set. Chunk load events only start arriving once the mod is initialised,
        // and spawn chunks load before that -- which meant a farm sitting in a spawn chunk
        // was invisible to the census while /lr here could see it perfectly well. Self
        // healing here is better than trying to enumerate loaded chunks, which Minecraft 26
        // does not expose.
        tracked.addAll(entityCounts.keySet());

        if (tracked.isEmpty()) {
            return WALK_COMPLETE;
        }

        // A snapshot, so chunks loading or unloading mid-walk cannot corrupt the sweep.
        List<Long> chunks = new ArrayList<>(tracked);
        Collections.sort(chunks);

        int index = (int) Math.clamp(resumeToken, 0L, chunks.size());
        while (index < chunks.size()) {
            long packed = chunks.get(index);
            index++;

            scratch.clear();
            CategoryCounts entities = entityCounts.get(packed);
            if (entities != null) {
                scratch.add(entities);
            }

            LevelChunk chunk = level.getChunkSource()
                    .getChunkNow(ChunkPos.getX(packed), ChunkPos.getZ(packed));
            if (chunk != null) {
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    scratch.addBlockEntity(FabricCategories.of(blockEntity));
                }
            }

            if (!sink.accept(new ChunkKey(ChunkPos.getX(packed), ChunkPos.getZ(packed)), scratch)) {
                return index;
            }
        }

        pendingEntityCounts = null;
        return WALK_COMPLETE;
    }

    /** Entity counts for the pass in progress, so a resumed walk stays consistent. */
    private Map<Long, CategoryCounts> pendingEntityCounts;

    private static Map<Long, CategoryCounts> gatherEntityCounts(ServerLevel level) {
        Map<Long, CategoryCounts> counts = new HashMap<>();
        for (Entity entity : level.getAllEntities()) {
            counts.computeIfAbsent(entity.chunkPosition().pack(), key -> CategoryCounts.empty())
                    .addEntity(FabricCategories.of(entity));
        }
        return counts;
    }

    @Override
    public ChunkDetail inspectChunk(WorldRef ref, int chunkX, int chunkZ) {
        ServerLevel level = findLevel(ref);
        ChunkKey key = new ChunkKey(chunkX, chunkZ);
        if (level == null) {
            return ChunkDetail.notLoaded(ref, key);
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        if (chunk == null) {
            return ChunkDetail.notLoaded(ref, key);
        }

        CategoryCounts counts = CategoryCounts.empty();
        Map<String, Integer> entityTypes = new HashMap<>();
        Map<String, Integer> blockEntityTypes = new HashMap<>();

        long packed = ChunkPos.pack(chunkX, chunkZ);
        for (Entity entity : level.getAllEntities()) {
            if (entity.chunkPosition().pack() != packed) {
                continue;
            }
            counts.addEntity(FabricCategories.of(entity));
            entityTypes.merge(
                    net.minecraft.world.entity.EntityType.getKey(entity.getType()).toString(),
                    1, Integer::sum);
        }
        for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet()) {
            counts.addBlockEntity(FabricCategories.of(entry.getValue()));
            blockEntityTypes.merge(
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE
                            .getKey(entry.getValue().getType()).toString(),
                    1, Integer::sum);
        }

        return new ChunkDetail(ref, key, true, counts, entityTypes, blockEntityTypes);
    }

    /**
     * Delivers an alert to console and to staff who asked for them.
     *
     * <p>Never broadcast. Ordinary players learning the server is struggling helps nobody.
     */
    @Override
    public void dispatchAlert(AlertMessage message) {
        var component = FabricTextRenderer.render(message.body());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (permissions.check(player.createCommandSourceStack(), Permissions.ALERTS)) {
                player.sendSystemMessage(component);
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
        return FabricLoader.getInstance().getConfigDir().resolve(LagRadar.ID);
    }

    @Override
    public LrLogger logger() {
        return logger;
    }

    // ------------------------------------------------------------------ helpers

    private ServerLevel findLevel(WorldRef ref) {
        for (ServerLevel level : server.getAllLevels()) {
            if (levelName(level).equals(ref.name())) {
                return level;
            }
        }
        return null;
    }

    static WorldRef toRef(ServerLevel level) {
        return new WorldRef(levelName(level), level.dimension().identifier().getPath());
    }

    /** The dimension's path, e.g. {@code overworld}, used as the admin-facing name. */
    static String levelName(ServerLevel level) {
        return level.dimension().identifier().getPath();
    }

    List<String> onlinePlayerNames() {
        List<String> names = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            names.add(player.getScoreboardName());
        }
        return names;
    }
}
