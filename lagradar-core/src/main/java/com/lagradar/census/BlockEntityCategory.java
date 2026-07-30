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

/**
 * Block entity groupings with a rough per-block tick cost weight.
 *
 * <p>The spread here is wider than for entities because block entities differ
 * enormously: a hopper does work every single tick whether or not anything is
 * happening, while a sign does nothing at all.
 */
public enum BlockEntityCategory {

    /**
     * Hoppers. The heaviest weight: each one polls for items on a fixed interval
     * regardless of whether anything is moving, so cost scales with count alone.
     */
    HOPPER("Hoppers", 2.0),

    /** Mob spawners. Repeated spawn attempts and player proximity checks. */
    SPAWNER("Spawners", 1.2),

    /** Furnaces, smokers, blast furnaces. Only meaningful while lit. */
    FURNACE_LIKE("Furnaces", 0.5),

    /** Brewing stands. Similar to furnaces while active. */
    BREWING("Brewing stands", 0.4),

    /** Chests, barrels, shulker boxes. Effectively free unless a player has one open. */
    CHEST_LIKE("Containers", 0.05),

    /** Signs, banners, skulls, and similar. Negligible. */
    OTHER("Other blocks", 0.02);

    private final String displayName;
    private final double defaultWeight;

    BlockEntityCategory(String displayName, double defaultWeight) {
        this.displayName = displayName;
        this.defaultWeight = defaultWeight;
    }

    public String displayName() {
        return displayName;
    }

    public double defaultWeight() {
        return defaultWeight;
    }

    public String configKey() {
        return name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    }
}
