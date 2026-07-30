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
package com.lagradar.command;

import java.util.List;

/**
 * Permission nodes.
 *
 * <p>Identical strings on both platforms, so a LuckPerms setup configures Lag Radar
 * the same way whether the server runs Paper or Fabric. Splitting these by capability
 * rather than lumping everything under one node lets an owner give moderators
 * visibility without also granting configuration access.
 */
public final class Permissions {

    /** Status, performance, worlds, help. The baseline "let me look" permission. */
    public static final String USE = "lagradar.use";

    /** Hotspots and entity breakdowns. */
    public static final String HOTSPOTS = "lagradar.hotspots";

    /** Deep inspection of a specific area. Separate because it is the one unbudgeted scan. */
    public static final String INSPECT = "lagradar.inspect";

    public static final String INCIDENTS = "lagradar.incidents";

    /** Generating reports, which may contain server detail worth restricting. */
    public static final String REPORT = "lagradar.report";

    /** Receiving lag alerts in chat. */
    public static final String ALERTS = "lagradar.alerts";

    public static final String RELOAD = "lagradar.reload";

    /** Implies every other node. */
    public static final String ADMIN = "lagradar.admin";

    /** Every node, for platform registration and documentation. */
    public static final List<String> ALL = List.of(
            USE, HOTSPOTS, INSPECT, INCIDENTS, REPORT, ALERTS, RELOAD, ADMIN);

    /** Nodes that require operator level 3 on Fabric when no permissions mod is present. */
    public static final List<String> ELEVATED = List.of(RELOAD, ADMIN);

    private Permissions() {
        throw new AssertionError("No instances.");
    }
}
