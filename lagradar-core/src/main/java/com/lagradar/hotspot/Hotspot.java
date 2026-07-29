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
package com.lagradar.hotspot;

import com.lagradar.census.CategoryCounts;
import com.lagradar.platform.ChunkKey;
import com.lagradar.platform.WorldRef;
import java.util.List;

/**
 * A suspicious area, with the evidence that makes it suspicious.
 *
 * <p>An area rather than a chunk, because admins think in places. A single farm
 * spanning nine chunks reported as nine near-identical rows buries everything else
 * on the screen and tells the reader nothing they could not work out from one row.
 *
 * @param chunkSpan how many chunks across the merged area is
 * @param score     ranking score; comparable within one report, not an absolute unit
 */
public record Hotspot(
        WorldRef world,
        ChunkKey center,
        int chunkSpan,
        int chunkCount,
        double score,
        CategoryCounts counts,
        List<Reason> reasons) {

    public Hotspot {
        reasons = List.copyOf(reasons);
    }

    /** Approximate block coordinates at the centre, for an admin to teleport to. */
    public int blockX() {
        return center.centerBlockX();
    }

    public int blockZ() {
        return center.centerBlockZ();
    }

    /** The command that inspects this area, used for click-to-run. */
    public String inspectCommand() {
        return "/lagradar inspect " + world.name() + " " + center.x() + " " + center.z();
    }

    /** Human location, e.g. {@code -412, 1180 in world}. */
    public String locationLabel() {
        return blockX() + ", " + blockZ() + " in " + world.name();
    }

    public Hotspot withReasons(List<Reason> newReasons) {
        return new Hotspot(world, center, chunkSpan, chunkCount, score, counts, newReasons);
    }
}
