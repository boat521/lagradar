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
 * <p>Four, for five commands. An earlier version had eight, which meant an owner had to
 * read documentation to work out how to let a moderator look at the TPS. The split that
 * actually matters is between looking, sharing server detail, and changing settings.
 */
public final class Permissions {

    /** Look at diagnostics: {@code /lr}, {@code info}, {@code here}, {@code history}. */
    public static final String USE = "lagradar.use";

    /** Generate reports, which contain server and JVM detail worth restricting. */
    public static final String REPORT = "lagradar.report";

    /** Receive lag alerts in chat. */
    public static final String ALERTS = "lagradar.alerts";

    /** Change configuration, and implies everything above. */
    public static final String ADMIN = "lagradar.admin";

    /** Every node, for platform registration and documentation. */
    public static final List<String> ALL = List.of(USE, REPORT, ALERTS, ADMIN);

    /** Nodes requiring operator level 3 where no permissions system is present. */
    public static final List<String> ELEVATED = List.of(ADMIN);

    private Permissions() {
        throw new AssertionError("No instances.");
    }
}
