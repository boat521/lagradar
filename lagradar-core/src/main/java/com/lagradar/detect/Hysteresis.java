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

/**
 * A threshold gate that will not flap.
 *
 * <p>Every detector composes this rather than comparing against a number itself, so
 * the anti-noise behaviour is implemented and proven exactly once. Alert restraint is
 * treated as a correctness property here: an admin who mutes Lag Radar because it
 * cries wolf gets no value from it at all.
 *
 * <p>Three mechanisms combine:
 *
 * <ol>
 *   <li><b>A band, not a line.</b> The gate arms at {@code enter} and only disarms
 *       below {@code exit}. A value dithering across {@code enter} stays armed, so it
 *       cannot produce repeated activations.
 *   <li><b>A minimum duration.</b> The condition must persist before it counts.
 *   <li><b>Onset is the crossing, not the confirmation.</b> {@link #activeSinceMillis()}
 *       reports when the value first entered the band, which is when the server
 *       actually changed. Reporting the confirmation time instead would tell admins
 *       the problem started fifteen seconds later than it did.
 * </ol>
 */
public final class Hysteresis {

    private final double enter;
    private final double exit;
    private final long minDurationMillis;

    private boolean armed;
    private boolean active;
    private long armedSinceMillis = -1L;

    /**
     * @param enter             value at or above which the gate arms
     * @param exit              value below which it disarms; must not exceed {@code enter}
     * @param minDurationMillis how long it must stay armed before activating
     */
    public Hysteresis(double enter, double exit, long minDurationMillis) {
        if (exit > enter) {
            throw new IllegalArgumentException(
                    "exit (" + exit + ") must not exceed enter (" + enter + "); "
                            + "an inverted band would arm and disarm on the same value forever");
        }
        if (minDurationMillis < 0L) {
            throw new IllegalArgumentException("minDurationMillis must not be negative");
        }
        this.enter = enter;
        this.exit = exit;
        this.minDurationMillis = minDurationMillis;
    }

    /**
     * Feeds an observation.
     *
     * @return whether the gate is active after this observation
     */
    public boolean update(double value, long nowMillis) {
        if (!Double.isFinite(value)) {
            return active;
        }

        if (armed) {
            if (value < exit) {
                armed = false;
                active = false;
                armedSinceMillis = -1L;
            } else if (!active && nowMillis - armedSinceMillis >= minDurationMillis) {
                active = true;
            }
        } else if (value >= enter) {
            armed = true;
            armedSinceMillis = nowMillis;
            active = minDurationMillis == 0L;
        }

        return active;
    }

    public boolean isActive() {
        return active;
    }

    /**
     * When the value first entered the band, or -1 when not armed.
     *
     * <p>This is the incident onset an admin sees, so it is deliberately the crossing
     * time rather than the activation time.
     */
    public long activeSinceMillis() {
        return armedSinceMillis;
    }

    public void reset() {
        armed = false;
        active = false;
        armedSinceMillis = -1L;
    }

    public double enterThreshold() {
        return enter;
    }

    public double exitThreshold() {
        return exit;
    }
}
