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
package com.lagradar.detect;

import com.lagradar.stats.WindowStats;

/**
 * How the server is doing, in words an administrator does not have to learn.
 *
 * <p>Only three states are ever shown. An earlier version had five, and it reported
 * {@code SEVERE} on a server running at 18 ms with a full 20 TPS — which is the worst
 * kind of wrong, because it teaches people to ignore the tool.
 *
 * <p>The fix is that severity is now derived from <b>measured impact</b> rather than from
 * a ratio against a learned baseline. Whatever any individual detector thinks, the
 * displayed state is capped by {@link #fromImpact}: it is physically impossible to report
 * {@code LAGGING} while TPS is 20 and ticks are comfortably inside budget.
 */
public enum Severity {

    /** Nothing worth mentioning. */
    OK("Healthy"),

    /**
     * Worth knowing, never alerted on, never opens an incident.
     *
     * <p>Displays as healthy. This is where single tick spikes live — a lone spike is
     * real information and not a problem.
     */
    NOTICE("Healthy"),

    /** Ticks are running long, but the server is still delivering full tick rate. */
    SLOW("Slow"),

    /** Tick rate is actually dropping. Players can feel this. */
    LAGGING("Lagging");

    /** Ticks longer than this are eating into the budget noticeably. */
    private static final double SLOW_MSPT = 35.0;

    /** A tick has 50 ms of budget; past it the server cannot keep up. */
    private static final double LAGGING_MSPT = 50.0;

    /** Below full tick rate by enough to be felt. */
    private static final double LAGGING_TPS = 19.0;

    /**
     * Badly overrun ticks in a window that constitute a stutter pattern rather than a
     * one-off. One long tick is a chunk save; five is something players complain about.
     */
    private static final int REPEATED_STUTTER_TICKS = 5;

    private final String displayName;

    Severity(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public boolean atLeast(Severity other) {
        return ordinal() >= other.ordinal();
    }

    public boolean isWorseThan(Severity other) {
        return ordinal() > other.ordinal();
    }

    /** The threshold at which an incident opens and an alert is worth sending. */
    public boolean warrantsIncident() {
        return atLeast(SLOW);
    }

    public static Severity max(Severity a, Severity b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }

    /**
     * The state the measurements alone justify.
     *
     * <p>This is the ceiling on what anything else may claim. A detector may be certain
     * that something is unusual, but if the server is delivering 20 TPS with ticks well
     * inside budget then it is not lagging, and saying so would be false.
     */
    public static Severity fromImpact(WindowStats window) {
        if (!window.hasData()) {
            return OK;
        }
        if (window.tps() < LAGGING_TPS || window.meanMspt() >= LAGGING_MSPT) {
            return LAGGING;
        }
        if (window.meanMspt() >= SLOW_MSPT) {
            return SLOW;
        }

        // The tail counts too. A server can average a healthy 20 ms while stuttering
        // several times a minute, and players feel the stutter even though the mean hides
        // it completely. A percentile cannot see this -- six bad ticks among twelve hundred
        // do not move p99 -- so the badly-overrun ticks are counted directly.
        if (window.badlyOverrunTicks() >= REPEATED_STUTTER_TICKS) {
            return SLOW;
        }
        return OK;
    }

    /** Caps a claimed severity at what the measurements actually support. */
    public Severity cappedBy(Severity ceiling) {
        return ordinal() <= ceiling.ordinal() ? this : ceiling;
    }
}
