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

/**
 * Kinds of thing that can plausibly be contributing to a slowdown.
 *
 * <p>Non-spatial types sit alongside {@link #SPATIAL} deliberately. Lag frequently
 * has nothing to do with a place, and a tool that can only name locations will name
 * one whether or not it belongs there.
 */
public enum ContributorType {

    /** A specific area of a world. */
    SPATIAL("Suspicious area"),

    /** The JVM is struggling with its heap. */
    MEMORY_PRESSURE("Memory pressure"),

    /** Chunks are loading and unloading rapidly. */
    CHUNK_CHURN("Chunk loading"),

    /** Substantially more players than usual. */
    PLAYER_LOAD("Player load"),

    /** One dimension holds a disproportionate share of the work. */
    WORLD_IMBALANCE("World imbalance"),

    /**
     * Nothing cleared the evidence bar.
     *
     * <p>Not an error and not a failure. When the world looks unremarkable, saying
     * so and pointing at a profiler is far more useful than nominating whichever
     * farm happened to be largest.
     */
    UNKNOWN("No clear contributor");

    private final String displayName;

    ContributorType(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public boolean isSpatial() {
        return this == SPATIAL;
    }
}
