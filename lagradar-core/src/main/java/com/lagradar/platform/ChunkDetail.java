
package com.lagradar.platform;

import com.lagradar.census.CategoryCounts;
import java.util.Map;

/**
 * Full detail for one chunk, produced only by an explicit {@code /lagradar inspect}.
 *
 * <p>Unlike the census this carries exact type names rather than categories, because
 * an admin who has narrowed the problem to one chunk wants to know it is zombies
 * specifically, not "hostile mobs".
 *
 * @param entityTypes      exact type name to count, e.g. {@code minecraft:item}
 * @param blockEntityTypes exact type name to count, e.g. {@code minecraft:hopper}
 */
public record ChunkDetail(
        WorldRef world,
        ChunkKey chunk,
        boolean loaded,
        CategoryCounts counts,
        Map<String, Integer> entityTypes,
        Map<String, Integer> blockEntityTypes) {

    public ChunkDetail {
        entityTypes = Map.copyOf(entityTypes);
        blockEntityTypes = Map.copyOf(blockEntityTypes);
    }

    public static ChunkDetail notLoaded(WorldRef world, ChunkKey chunk) {
        return new ChunkDetail(world, chunk, false, CategoryCounts.empty(), Map.of(), Map.of());
    }
}
