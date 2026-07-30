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
import java.util.ArrayList;
import java.util.List;

/**
 * A suspicious area, with the evidence that makes it suspicious.
 *
 * <p>An area rather than a chunk, because admins think in places. A single farm
 * spanning nine chunks reported as nine near-identical rows buries everything else
 * on the screen and tells the reader nothing they could not work out from one row.
 *
 * @param chunkSpan how many chunks across the merged area is
 * @param members   the exact chunks merged into this area. Kept so the previous
 *                  census pass can be summed over precisely the same chunks; a
 *                  bounding-box approximation would both miss members of an
 *                  irregularly shaped build and count neighbours that are not part
 *                  of it, corrupting the growth comparison.
 * @param score     ranking score; comparable within one report, not an absolute unit
 */
public record Hotspot(
        WorldRef world,
        ChunkKey center,
        int chunkSpan,
        List<ChunkKey> members,
        double score,
        CategoryCounts counts,
        List<Reason> reasons) {

    public Hotspot {
        members = List.copyOf(members);
        reasons = List.copyOf(reasons);
    }

    /** Convenience for a single-chunk area. */
    public static Hotspot single(
            WorldRef world, ChunkKey chunk, double score, CategoryCounts counts, List<Reason> reasons) {
        return new Hotspot(world, chunk, 1, List.of(chunk), score, counts, reasons);
    }

    public int chunkCount() {
        return members.size();
    }

    /** Approximate block coordinates at the centre, for an admin to teleport to. */
    public int blockX() {
        return center.centerBlockX();
    }

    public int blockZ() {
        return center.centerBlockZ();
    }

    /**
     * The command that looks inside this area, used for click-to-run.
     *
     * <p>Must stay in step with the actual command surface. It did not once, and clicking
     * an area produced "Incorrect argument for command" -- which is worse than the link not
     * being there. A test now parses every clickable command in rendered output.
     */
    public String inspectCommand() {
        return "/lr here " + world.name() + " " + center.x() + " " + center.z();
    }

    /** Human location, e.g. {@code -412, 1180 in world}. */
    public String locationLabel() {
        return blockX() + ", " + blockZ() + " in " + world.name();
    }

    public Hotspot withReasons(List<Reason> newReasons) {
        return new Hotspot(world, center, chunkSpan, members, score, counts, newReasons);
    }

    public Hotspot withScore(double newScore) {
        return new Hotspot(world, center, chunkSpan, members, newScore, counts, reasons);
    }

    /** Sums a per-chunk value across exactly this area's members. */
    public double sumOverMembers(java.util.function.ToDoubleFunction<ChunkKey> valueOf) {
        double total = 0.0;
        for (ChunkKey member : new ArrayList<>(members)) {
            total += valueOf.applyAsDouble(member);
        }
        return total;
    }
}
