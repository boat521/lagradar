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
package com.lagradar.stats;

/**
 * One second of cheap server health values.
 *
 * <p>Everything here must be O(1) to obtain on both platforms. Entity and block
 * entity counts are deliberately absent: they are gathered by the census at a much
 * lower cadence because they are not free to compute.
 *
 * @param gcCount      cumulative collections since JVM start; only deltas are meaningful
 * @param gcTimeMillis cumulative collection time since JVM start; only deltas are meaningful
 */
public record HealthSample(
        long epochMillis,
        int players,
        long heapUsed,
        long heapMax,
        long gcCount,
        long gcTimeMillis,
        int loadedChunks,
        int worlds,
        int entities,
        int blockEntities) {

    public double heapFraction() {
        return heapMax <= 0L ? 0.0 : heapUsed / (double) heapMax;
    }
}
