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
package com.lagradar.platform;

/**
 * Chunk coordinates.
 *
 * <p>{@link #packed()} exists so hot maps can key on a primitive {@code long} rather
 * than boxing a record, which matters when the census touches thousands of chunks.
 */
public record ChunkKey(int x, int z) {

    public long packed() {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    public static ChunkKey unpack(long packed) {
        return new ChunkKey((int) (packed >> 32), (int) packed);
    }

    /** Block coordinate at the centre of this chunk. */
    public int centerBlockX() {
        return (x << 4) + 8;
    }

    public int centerBlockZ() {
        return (z << 4) + 8;
    }

    /** Chebyshev distance, which is the right metric for 8-connected adjacency. */
    public int chebyshevDistance(ChunkKey other) {
        return Math.max(Math.abs(x - other.x), Math.abs(z - other.z));
    }

    @Override
    public String toString() {
        return "[" + x + ", " + z + "]";
    }
}
