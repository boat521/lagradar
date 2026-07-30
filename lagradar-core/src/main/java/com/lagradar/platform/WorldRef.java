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

import java.util.Objects;

/**
 * A world or dimension, identified by name.
 *
 * <p>Deliberately a value object rather than a handle. Core must never hold a
 * reference to a live platform world, because a world can be unloaded between the
 * tick that observed it and the tick that reports on it.
 *
 * @param name           the world's name as an admin would type it
 * @param dimensionType  e.g. {@code overworld}, {@code the_nether}, {@code the_end}
 */
public record WorldRef(String name, String dimensionType) {

    public WorldRef {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(dimensionType, "dimensionType");
    }

    /** Short label for tables, e.g. {@code nether}. */
    public String shortLabel() {
        return switch (dimensionType) {
            case "minecraft:the_nether", "the_nether" -> "nether";
            case "minecraft:the_end", "the_end" -> "end";
            case "minecraft:overworld", "overworld" -> "overworld";
            default -> dimensionType;
        };
    }
}
