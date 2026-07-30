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
 * Entity groupings with a rough per-entity tick cost weight.
 *
 * <p>Weights are relative, not absolute milliseconds. They exist so that a hundred
 * villagers outrank a hundred item frames when ranking suspicious areas, which
 * matches how these entities actually behave on a server.
 *
 * <p>These are starting weights and every one is configurable. They encode a
 * reasonable prior, not a measurement of a specific server.
 */
public enum EntityCategory {

    /** Dropped items. The classic cause: they merge poorly and accumulate silently. */
    ITEM("Items", 1.0),

    /** Hostile mobs. Pathfinding and target selection dominate their cost. */
    HOSTILE("Hostile mobs", 0.9),

    /** Passive mobs. Cheaper than hostiles, but breeding makes them multiply. */
    PASSIVE("Passive mobs", 0.5),

    /**
     * Villagers and wandering traders. The heaviest weight by a wide margin: brain
     * ticking, POI lookups, and gossip cost far more per entity than ordinary AI.
     */
    VILLAGER("Villagers", 2.5),

    /** Minecarts of every kind. Hopper minecarts in particular poll constantly. */
    MINECART("Minecarts", 1.4),

    /** Arrows, tridents, thrown items. Individually cheap, occasionally numerous. */
    PROJECTILE("Projectiles", 0.5),

    /** Experience orbs. Merge behaviour degrades badly in bulk. */
    XP_ORB("XP orbs", 0.7),

    /** Item frames, armour stands, display entities. Nearly free to tick. */
    DISPLAY("Displays", 0.1),

    /** Everything else, including players. */
    OTHER("Other entities", 0.2);

    private final String displayName;
    private final double defaultWeight;

    EntityCategory(String displayName, double defaultWeight) {
        this.displayName = displayName;
        this.defaultWeight = defaultWeight;
    }

    public String displayName() {
        return displayName;
    }

    public double defaultWeight() {
        return defaultWeight;
    }

    /** Config key form, e.g. {@code xp-orb}. */
    public String configKey() {
        return name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    }
}
