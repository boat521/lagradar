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
package com.lagradar.census;

import java.util.Arrays;

/**
 * Entity and block entity counts for one chunk or one aggregate.
 *
 * <p>Backed by two small fixed-length {@code int} arrays rather than a map. The
 * census touches this object once per chunk on the server thread, so avoiding map
 * boxing and hashing here is worth the slight loss of expressiveness.
 *
 * <p>Mutable by design: the census reuses a single instance while scanning a chunk
 * and only copies when a chunk is retained as a candidate hotspot.
 */
public final class CategoryCounts {

    private static final EntityCategory[] ENTITY_VALUES = EntityCategory.values();
    private static final BlockEntityCategory[] BLOCK_VALUES = BlockEntityCategory.values();

    private final int[] entities = new int[ENTITY_VALUES.length];
    private final int[] blockEntities = new int[BLOCK_VALUES.length];

    public static CategoryCounts empty() {
        return new CategoryCounts();
    }

    public void addEntity(EntityCategory category) {
        entities[category.ordinal()]++;
    }

    public void addEntities(EntityCategory category, int count) {
        entities[category.ordinal()] += count;
    }

    public void addBlockEntity(BlockEntityCategory category) {
        blockEntities[category.ordinal()]++;
    }

    public void addBlockEntities(BlockEntityCategory category, int count) {
        blockEntities[category.ordinal()] += count;
    }

    public int of(EntityCategory category) {
        return entities[category.ordinal()];
    }

    public int of(BlockEntityCategory category) {
        return blockEntities[category.ordinal()];
    }

    public int totalEntities() {
        int total = 0;
        for (int count : entities) {
            total += count;
        }
        return total;
    }

    public int totalBlockEntities() {
        int total = 0;
        for (int count : blockEntities) {
            total += count;
        }
        return total;
    }

    public int total() {
        return totalEntities() + totalBlockEntities();
    }

    public boolean isEmpty() {
        return total() == 0;
    }

    /** Adds {@code other} into this instance. */
    public void add(CategoryCounts other) {
        for (int i = 0; i < entities.length; i++) {
            entities[i] += other.entities[i];
        }
        for (int i = 0; i < blockEntities.length; i++) {
            blockEntities[i] += other.blockEntities[i];
        }
    }

    public CategoryCounts copy() {
        CategoryCounts copy = new CategoryCounts();
        System.arraycopy(entities, 0, copy.entities, 0, entities.length);
        System.arraycopy(blockEntities, 0, copy.blockEntities, 0, blockEntities.length);
        return copy;
    }

    public void clear() {
        Arrays.fill(entities, 0);
        Arrays.fill(blockEntities, 0);
    }

    /**
     * Cost-weighted total using the supplied weights.
     *
     * @param entityWeights      indexed by {@link EntityCategory#ordinal()}
     * @param blockEntityWeights indexed by {@link BlockEntityCategory#ordinal()}
     */
    public double weighted(double[] entityWeights, double[] blockEntityWeights) {
        double total = 0.0;
        for (int i = 0; i < entities.length; i++) {
            total += entities[i] * entityWeights[i];
        }
        for (int i = 0; i < blockEntities.length; i++) {
            total += blockEntities[i] * blockEntityWeights[i];
        }
        return total;
    }

    /** The single entity category contributing the most weighted cost, or null when empty. */
    public EntityCategory dominantEntityCategory(double[] entityWeights) {
        EntityCategory best = null;
        double bestScore = 0.0;
        for (EntityCategory category : ENTITY_VALUES) {
            double score = entities[category.ordinal()] * entityWeights[category.ordinal()];
            if (score > bestScore) {
                bestScore = score;
                best = category;
            }
        }
        return best;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("CategoryCounts{");
        for (EntityCategory category : ENTITY_VALUES) {
            if (entities[category.ordinal()] > 0) {
                sb.append(category).append('=').append(entities[category.ordinal()]).append(' ');
            }
        }
        for (BlockEntityCategory category : BLOCK_VALUES) {
            if (blockEntities[category.ordinal()] > 0) {
                sb.append(category).append('=').append(blockEntities[category.ordinal()]).append(' ');
            }
        }
        return sb.append('}').toString();
    }
}
