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
package com.lagradar;

/**
 * Product identity.
 *
 * <p>The display name carries a space; every technical identifier does not. Minecraft
 * forbids spaces in plugin names and mod ids, so the two forms must stay distinct.
 * Never hardcode either string elsewhere.
 */
public final class LagRadar {

    /** Human-facing product name. Used in all messages, documentation, and listings. */
    public static final String NAME = "Lag Radar";

    /** Technical identifier: Fabric mod id, config directory, command root. */
    public static final String ID = "lagradar";

    /** Paper plugin name and data directory. */
    public static final String PLUGIN_NAME = "LagRadar";

    public static final String VERSION = "1.0.0";

    public static final String TAGLINE = "Find what's causing the lag.";

    /** The single Minecraft version this build has been tested against. */
    public static final String SUPPORTED_MINECRAFT = "26.2";

    private LagRadar() {
        throw new AssertionError("No instances.");
    }
}
