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

import java.util.List;

/**
 * Refuses to run on a Minecraft version this build was not tested against.
 *
 * <p>Deliberately strict. Lag Radar reads server internals — entity distribution,
 * block entity counts, tick timing — and reports conclusions an administrator will
 * act on. If Minecraft changes something underneath it, the failure mode is not a
 * crash but <em>confidently wrong diagnostics</em>, which is worse than no diagnostics
 * at all: it sends someone to demolish a farm that was never the problem.
 *
 * <p>So a new Minecraft release requires a new Lag Radar release that has actually
 * been tested. That is a real cost, and it is the right trade for a tool whose entire
 * value is being trustworthy.
 */
public final class VersionGate {

    /** Versions this build has been built and runtime-tested against. */
    public static final List<String> SUPPORTED = List.of("26.2");

    /** The outcome of a version check. */
    public record Result(boolean supported, String message) {
    }

    private VersionGate() {
        throw new AssertionError("No instances.");
    }

    /**
     * Checks a reported Minecraft version.
     *
     * @param minecraftVersion as reported by the platform, e.g. {@code 26.2}
     */
    public static Result check(String minecraftVersion) {
        if (minecraftVersion == null || minecraftVersion.isBlank()) {
            return new Result(false, LagRadar.NAME + " could not determine the Minecraft version, "
                    + "so it has not started. Supported: " + String.join(", ", SUPPORTED) + ".");
        }

        String version = minecraftVersion.trim();
        for (String supported : SUPPORTED) {
            if (version.equals(supported)) {
                return new Result(true, "");
            }
        }

        return new Result(false, buildRefusal(version));
    }

    private static String buildRefusal(String version) {
        return LagRadar.NAME + " " + LagRadar.VERSION + " has not started, because it has "
                + "only been tested on Minecraft " + String.join(", ", SUPPORTED)
                + " and this server is running " + version + "."
                + System.lineSeparator()
                + "  This is deliberate. " + LagRadar.NAME + " reports conclusions you would "
                + "act on, and on an untested version it could be confidently wrong rather "
                + "than merely broken."
                + System.lineSeparator()
                + "  Check for a build that supports " + version
                + " at https://modrinth.com/plugin/lagradar";
    }
}
