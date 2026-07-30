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

import com.lagradar.alert.AlertMessage;
import java.nio.file.Path;
import java.util.List;

/**
 * Everything Lag Radar's engine needs from a Minecraft server, and nothing more.
 *
 * <p>This is the only seam between the diagnostic engine and a platform. Core never
 * sees a Bukkit, Paper, Minecraft, or Fabric type; platforms never contain
 * diagnostic logic. Adding NeoForge later means implementing this interface, not
 * reimplementing the product.
 *
 * <p><b>Contract:</b> implementations must never hand a live platform object across
 * this boundary. Only value types cross it, because a world, chunk, or entity that
 * was valid on one tick may be gone on the next.
 */
public interface PlatformBridge {

    /** Static-ish environment description, used in reports. May be cached. */
    PlatformInfo info();

    /** O(1) health values. Called once per second on the server thread. */
    ServerSample sampleServer();

    List<WorldRef> worlds();

    /** Per-world counts obtained without a full scan. */
    WorldTotals worldTotals(WorldRef world);

    /**
     * Feeds loaded chunks of {@code world} into {@code sink} until the sink declines
     * to continue, then returns a token for resuming exactly where it stopped.
     *
     * <p>The token is opaque to core, which lets each platform pick its cheapest
     * traversal. It is <b>advisory</b>: chunks may have loaded or unloaded since the
     * previous call, so implementations must clamp it rather than trusting it to
     * identify a specific chunk.
     *
     * @param resumeToken 0 to start a fresh pass, otherwise a token from a prior call
     * @return a token to pass next time, or {@link #WALK_COMPLETE} when the world is done
     */
    long walkChunks(WorldRef world, long resumeToken, ChunkCensusSink sink);

    /** Returned by {@link #walkChunks} once every loaded chunk in the world was visited. */
    long WALK_COMPLETE = -1L;

    /** Full detail for one chunk. On-demand only: this is not budgeted. */
    ChunkDetail inspectChunk(WorldRef world, int chunkX, int chunkZ);

    /** Delivers an alert to console, permitted players, and any configured webhook. */
    void dispatchAlert(AlertMessage message);

    LrScheduler scheduler();

    /** Where config, incident history, and reports live. */
    Path dataDirectory();

    LrLogger logger();
}
