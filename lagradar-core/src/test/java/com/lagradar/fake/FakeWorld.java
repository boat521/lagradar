package com.lagradar.fake;

import com.lagradar.census.BlockEntityCategory;
import com.lagradar.census.CategoryCounts;
import com.lagradar.census.EntityCategory;
import com.lagradar.platform.ChunkKey;
import com.lagradar.platform.WorldRef;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A world made of whatever chunks a test says it contains. */
public final class FakeWorld {

    private final WorldRef ref;

    /** Insertion-ordered so walk order is deterministic and resume tests are meaningful. */
    private final Map<Long, CategoryCounts> chunks = new LinkedHashMap<>();

    public FakeWorld(String name, String dimensionType) {
        this.ref = new WorldRef(name, dimensionType);
    }

    public WorldRef ref() {
        return ref;
    }

    public FakeWorld put(int chunkX, int chunkZ, CategoryCounts counts) {
        chunks.put(new ChunkKey(chunkX, chunkZ).packed(), counts);
        return this;
    }

    public FakeWorld withEntities(int chunkX, int chunkZ, EntityCategory category, int count) {
        CategoryCounts counts = chunkAt(chunkX, chunkZ);
        counts.addEntities(category, count);
        return this;
    }

    public FakeWorld withBlockEntities(int chunkX, int chunkZ, BlockEntityCategory category, int count) {
        CategoryCounts counts = chunkAt(chunkX, chunkZ);
        counts.addBlockEntities(category, count);
        return this;
    }

    /** Replaces the count for one category, which is how a growing cluster is simulated. */
    public void setEntities(int chunkX, int chunkZ, EntityCategory category, int count) {
        CategoryCounts existing = chunkAt(chunkX, chunkZ);
        int current = existing.of(category);
        existing.addEntities(category, count - current);
    }

    public int count(int chunkX, int chunkZ, EntityCategory category) {
        CategoryCounts counts = chunks.get(new ChunkKey(chunkX, chunkZ).packed());
        return counts == null ? 0 : counts.of(category);
    }

    private CategoryCounts chunkAt(int chunkX, int chunkZ) {
        return chunks.computeIfAbsent(new ChunkKey(chunkX, chunkZ).packed(), ignored -> CategoryCounts.empty());
    }

    public List<Long> chunkKeys() {
        return new ArrayList<>(chunks.keySet());
    }

    public CategoryCounts countsFor(long packedKey) {
        return chunks.get(packedKey);
    }

    public int chunkCount() {
        return chunks.size();
    }

    public int totalEntities() {
        return chunks.values().stream().mapToInt(CategoryCounts::totalEntities).sum();
    }

    public int totalBlockEntities() {
        return chunks.values().stream().mapToInt(CategoryCounts::totalBlockEntities).sum();
    }
}
